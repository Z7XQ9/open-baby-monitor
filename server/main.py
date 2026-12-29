import hashlib
import json
import os
import re
import secrets
import sqlite3
import sys
import time
from contextlib import contextmanager, closing
from pathlib import Path

from fastapi import FastAPI, HTTPException, Request, Response
from fastapi.responses import JSONResponse

SERVER_VERSION = "0.0.6"
DB = Path("/var/lib/chuvicka-server/pairing.sqlite3")
CODE_TTL = 600
CODE_RE = re.compile(r"[0-9a-f]{32}")
TOKEN_RE = re.compile(r"[0-9a-f]{64}")

app = FastAPI(title="Open Baby Monitor Server", version=SERVER_VERSION,
              docs_url=None, redoc_url=None, openapi_url=None)

def digest(value):
    return hashlib.sha256(value.encode("ascii")).hexdigest()

@contextmanager
def transaction():
    os.umask(0o077)
    with closing(sqlite3.connect(DB, timeout=3)) as db:
        db.execute("PRAGMA foreign_keys=ON")
        with db:
            db.execute("BEGIN IMMEDIATE")
            db.execute("""CREATE TABLE IF NOT EXISTS devices (
                id TEXT PRIMARY KEY, role TEXT NOT NULL CHECK(role IN ('child','parent')),
                child_id TEXT REFERENCES devices(id), token_hash TEXT UNIQUE NOT NULL,
                revoked INTEGER NOT NULL DEFAULT 0,
                allowed INTEGER NOT NULL DEFAULT 1 CHECK(allowed IN (0,1)))""")
            # Upgrade existing databases in the same serialized transaction.
            if "allowed" not in {row[1] for row in db.execute("PRAGMA table_info(devices)")}:
                db.execute("ALTER TABLE devices ADD COLUMN allowed INTEGER NOT NULL DEFAULT 1 CHECK(allowed IN (0,1))")
            if "name" not in {row[1] for row in db.execute("PRAGMA table_info(devices)")}:
                db.execute("ALTER TABLE devices ADD COLUMN name TEXT")
            db.execute("""CREATE TABLE IF NOT EXISTS codes (
                code_hash TEXT PRIMARY KEY, kind TEXT NOT NULL,
                child_id TEXT REFERENCES devices(id), expires INTEGER NOT NULL)""")
            db.execute("DELETE FROM codes WHERE expires <= ?", (int(time.time()),))
            db.execute("""CREATE TABLE IF NOT EXISTS identity_test (
                sender TEXT PRIMARY KEY REFERENCES devices(id),
                source_fp TEXT NOT NULL, target_fp TEXT NOT NULL,
                message TEXT NOT NULL, expires INTEGER NOT NULL)""")
            db.execute("DELETE FROM identity_test WHERE expires<=?", (int(time.time()),))
            yield db

def issue_code(db, kind, child_id=None):
    # At most one outstanding code of each type per issuing child (or admin).
    db.execute("DELETE FROM codes WHERE kind=? AND child_id IS ?", (kind, child_id))
    code = secrets.token_hex(16)
    db.execute("INSERT INTO codes VALUES (?,?,?,?)",
               (digest(code), kind, child_id, int(time.time()) + CODE_TTL))
    return {"code": code, "expires_in": CODE_TTL}

def consume_code(db, code, kind):
    if not isinstance(code, str) or not CODE_RE.fullmatch(code):
        raise HTTPException(401, "Invalid or expired code")
    row = db.execute("SELECT child_id FROM codes WHERE code_hash=? AND kind=? AND expires>?",
                     (digest(code), kind, int(time.time()))).fetchone()
    if row is None:
        raise HTTPException(401, "Invalid or expired code")
    # Deletion and device creation commit in the same serialized transaction.
    db.execute("DELETE FROM codes WHERE code_hash=?", (digest(code),))
    return row[0]

def new_device(db, role, child_id=None):
    token, device_id = secrets.token_hex(32), secrets.token_hex(16)
    db.execute("INSERT INTO devices(id,role,child_id,token_hash) VALUES (?,?,?,?)",
               (device_id, role, child_id, digest(token)))
    return {"token": token, "role": role}

def authenticate(db, header, role=None):
    token = header.removeprefix("Bearer ")
    if not header.startswith("Bearer ") or not TOKEN_RE.fullmatch(token):
        raise HTTPException(401, "Invalid credentials")
    row = db.execute("SELECT id,role,child_id FROM devices WHERE token_hash=? AND revoked=0 AND allowed=1",
                     (digest(token),)).fetchone()
    if row is None:
        raise HTTPException(401, "Invalid credentials")
    if role and row[1] != role:
        raise HTTPException(403, "Role not allowed")
    if row[2] is not None and not db.execute(
        "SELECT id FROM devices WHERE id=? AND role='child' AND revoked=0", (row[2],)
    ).fetchone():
        raise HTTPException(401, "Child unavailable")
    return row

def reply(body):
    return JSONResponse(body, headers={"Cache-Control": "no-store"})

async def read_code(request):
    raw = bytearray()
    async for chunk in request.stream():
        if len(raw) + len(chunk) > 1024:
            raise HTTPException(413, "Request too large")
        raw.extend(chunk)
    try:
        body = json.loads(raw)
    except (ValueError, UnicodeError):
        raise HTTPException(400, "Invalid request")
    if not isinstance(body, dict) or set(body) != {"code"}:
        raise HTTPException(400, "Invalid request")
    return body["code"]

@app.get("/health")
async def health(response: Response):
    response.headers["Cache-Control"] = "no-store"
    return {"status": "ok", "service": "open-baby-monitor", "version": SERVER_VERSION}

@app.post("/api/v1/enroll")
async def enroll(request: Request):
    code = await read_code(request)
    with transaction() as db:
        consume_code(db, code, "enroll")
        result = new_device(db, "child")
    return reply(result)

@app.post("/api/v1/redeem")
async def redeem(request: Request):
    code = await read_code(request)
    with transaction() as db:
        child_id = consume_code(db, code, "invite")
        if not db.execute("SELECT id FROM devices WHERE id=? AND role='child' AND revoked=0",
                          (child_id,)).fetchone():
            raise HTTPException(401, "Invalid or expired code")
        result = new_device(db, "parent", child_id)
    return reply(result)

@app.post("/api/v1/invite")
def invite(request: Request):
    with transaction() as db:
        child_id, _, _ = authenticate(db, request.headers.get("authorization", ""), "child")
        result = issue_code(db, "invite", child_id)
    return reply(result)

def device_status(db, header):
    device_id, role, _ = authenticate(db, header)
    result = {"role": role}
    if role == "child":
        result["parents"] = db.execute(
            "SELECT COUNT(*) FROM devices WHERE child_id=? AND role='parent' AND revoked=0",
            (device_id,)
        ).fetchone()[0]
        # Only the owning child receives the roster, never tokens or token hashes.
        result["parent_units"] = [{"id": row[0], "allowed": bool(row[1]), "name": row[2]} for row in db.execute(
            "SELECT id,allowed,name FROM devices WHERE child_id=? AND role='parent' AND revoked=0 "
            "ORDER BY rowid LIMIT 100", (device_id,)
        )]
    return result

@app.get("/api/v1/status")
def status(request: Request):
    with transaction() as db:
        result = device_status(db, request.headers.get("authorization", ""))
    return reply(result)

def set_parent_access(db, header, parent_id, allowed):
    child_id, _, _ = authenticate(db, header, "child")
    if not isinstance(parent_id, str) or not CODE_RE.fullmatch(parent_id) or type(allowed) is not bool:
        raise HTTPException(400, "Invalid access request")
    updated = db.execute(
        "UPDATE devices SET allowed=? WHERE id=? AND child_id=? AND role='parent' AND revoked=0",
        (int(allowed), parent_id, child_id)
    )
    if updated.rowcount != 1:
        raise HTTPException(404, "Parent not found")
    return {"id": parent_id, "allowed": allowed}

@app.post("/api/v1/parent-access")
async def parent_access(request: Request):
    raw = bytearray()
    async for chunk in request.stream():
        if len(raw) + len(chunk) > 1024:
            raise HTTPException(413, "Request too large")
        raw.extend(chunk)
    try:
        body = json.loads(raw)
    except (ValueError, UnicodeError):
        raise HTTPException(400, "Invalid request")
    if not isinstance(body, dict) or set(body) != {"id", "allowed"}:
        raise HTTPException(400, "Invalid request")
    with transaction() as db:
        result = set_parent_access(db, request.headers.get("authorization", ""), body["id"], body["allowed"])
    return reply(result)

def manage_parent(db, header, body):
    child_id, _, _ = authenticate(db, header, "child")
    if not isinstance(body, dict):
        raise HTTPException(400, "Invalid request")
    parent_id = body.get("id")
    action = body.get("action")
    if not isinstance(parent_id, str) or not CODE_RE.fullmatch(parent_id):
        raise HTTPException(400, "Invalid parent ID")
    if action == "rename" and set(body) == {"id", "action", "name"}:
        name = body["name"]
        if not isinstance(name, str):
            raise HTTPException(400, "Invalid name")
        name = name.strip()
        if not 1 <= len(name) <= 60 or any(ord(c) < 32 or 127 <= ord(c) <= 159 or 0xD800 <= ord(c) <= 0xDFFF for c in name):
            raise HTTPException(400, "Invalid name")
        updated = db.execute(
            "UPDATE devices SET name=? WHERE id=? AND child_id=? AND role='parent' AND revoked=0",
            (name, parent_id, child_id))
    elif action == "remove" and set(body) == {"id", "action"}:
        updated = db.execute(
            "UPDATE devices SET revoked=1,allowed=0 WHERE id=? AND child_id=? AND role='parent' AND revoked=0",
            (parent_id, child_id))
    else:
        raise HTTPException(400, "Invalid request")
    if updated.rowcount != 1:
        raise HTTPException(404, "Parent not found")
    return {"id": parent_id, "action": action, "ok": True}

@app.post("/api/v1/parent-manage")
async def parent_manage(request: Request):
    raw = bytearray()
    async for chunk in request.stream():
        if len(raw) + len(chunk) > 1024:
            raise HTTPException(413, "Request too large")
        raw.extend(chunk)
    try:
        body = json.loads(raw)
    except (ValueError, UnicodeError):
        raise HTTPException(400, "Invalid request")
    with transaction() as db:
        result = manage_parent(db, request.headers.get("authorization", ""), body)
    return reply(result)

def leave_parent(db, header):
    # A paused or already revoked parent can only revoke its own credential.
    # This operation is idempotent, including retry after a lost response.
    token = header.removeprefix("Bearer ")
    if not header.startswith("Bearer ") or not TOKEN_RE.fullmatch(token):
        raise HTTPException(401, "Invalid credentials")
    updated = db.execute(
        "UPDATE devices SET revoked=1,allowed=0 WHERE token_hash=? AND role='parent'",
        (digest(token),))
    if updated.rowcount != 1:
        raise HTTPException(401, "Invalid credentials")
    return {"revoked": True}

@app.post("/api/v1/leave")
def leave(request: Request):
    with transaction() as db:
        result = leave_parent(db, request.headers.get("authorization", ""))
    return reply(result)

@app.post("/api/v1/revoke-parents")
def revoke_parents(request: Request):
    with transaction() as db:
        child_id, _, _ = authenticate(db, request.headers.get("authorization", ""), "child")
        db.execute("UPDATE devices SET revoked=1 WHERE child_id=?", (child_id,))
        db.execute("DELETE FROM codes WHERE child_id=?", (child_id,))
    return reply({"revoked": True})

# A bounded diagnostic mailbox. It is not a trusted key directory,
# authenticated session, media signaling API or authority on peer identity.
def identity_exchange(db, header, body):
    device_id, role, child_id = authenticate(db, header)
    fields = {"role", "from", "to", "nonce", "key", "offer", "answer_for", "answer"}
    if not isinstance(body, dict) or set(body) != fields or body["role"] != role:
        raise HTTPException(400, "Invalid identity test")
    for field in ("from", "to", "nonce"):
        if not isinstance(body[field], str) or not re.fullmatch(r"[0-9A-F]{64}", body[field]):
            raise HTTPException(400, "Invalid identity test")
    if body["from"] == body["to"]:
        raise HTTPException(400, "Invalid identity test")
    def valid_blob(value):
        return isinstance(value, str) and re.fullmatch(r"[A-Za-z0-9+/]{1,256}={0,2}", value) is not None
    if not valid_blob(body["key"]) or not valid_blob(body["offer"]):
        raise HTTPException(400, "Invalid identity test")
    if body["answer_for"] is not None or body["answer"] is not None:
        if not isinstance(body["answer_for"], str) or not re.fullmatch(r"[0-9A-F]{64}", body["answer_for"]) or not valid_blob(body["answer"]):
            raise HTTPException(400, "Invalid identity test")
    # At most one mailbox per device. The client must independently verify
    # every byte used in the test. Server-side checks only limit routing.
    db.execute("""INSERT INTO identity_test(sender,source_fp,target_fp,message,expires)
        VALUES (?,?,?,?,?) ON CONFLICT(sender) DO UPDATE SET
        source_fp=excluded.source_fp,target_fp=excluded.target_fp,
        message=excluded.message,expires=excluded.expires""",
        (device_id, body["from"], body["to"], json.dumps(body), int(time.time())+120))
    if role == "child":
        rows = db.execute("""SELECT m.message FROM identity_test m JOIN devices d ON d.id=m.sender
            WHERE d.child_id=? AND d.role='parent' AND d.allowed=1 AND d.revoked=0
            AND m.source_fp=? AND m.target_fp=? AND m.expires>? LIMIT 2""",
            (device_id, body["to"], body["from"], int(time.time()))).fetchall()
    else:
        rows = db.execute("""SELECT m.message FROM identity_test m JOIN devices d ON d.id=m.sender
            WHERE d.id=? AND d.role='child' AND d.allowed=1 AND d.revoked=0
            AND m.source_fp=? AND m.target_fp=? AND m.expires>? LIMIT 2""",
            (child_id, body["to"], body["from"], int(time.time()))).fetchall()
    # Ambiguous routing fails closed. Never pick an arbitrary candidate.
    if len(rows) > 1:
        raise HTTPException(409, "Ambiguous peer")
    return {"peer": json.loads(rows[0][0]) if rows else None}

@app.post("/api/v1/identity-test")
async def identity_test(request: Request):
    raw = bytearray()
    async for chunk in request.stream():
        if len(raw) + len(chunk) > 4096:
            raise HTTPException(413, "Request too large")
        raw.extend(chunk)
    try:
        body = json.loads(raw)
    except (ValueError, UnicodeError):
        raise HTTPException(400, "Invalid request")
    with transaction() as db:
        result = identity_exchange(db, request.headers.get("authorization", ""), body)
    return reply(result)

if __name__ == "__main__":
    if sys.argv[1:] != ["--enroll-code"]:
        sys.exit("Usage: python main.py --enroll-code")
    with transaction() as db:
        result = issue_code(db, "enroll")
    print(result["code"])
