import tempfile
import unittest
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
from fastapi import HTTPException
import main

class PairingTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.original = main.DB
        main.DB = Path(self.temp.name) / "pairing.sqlite3"

    def tearDown(self):
        main.DB = self.original
        self.temp.cleanup()

    def test_one_time_and_revocation(self):
        with main.transaction() as db:
            enrollment = main.issue_code(db, "enroll")["code"]
        with main.transaction() as db:
            main.consume_code(db, enrollment, "enroll")
            child = main.new_device(db, "child")
        with self.assertRaises(HTTPException):
            with main.transaction() as db:
                main.consume_code(db, enrollment, "enroll")
        with main.transaction() as db:
            child_id, _, _ = main.authenticate(db, "Bearer " + child["token"], "child")
            code = main.issue_code(db, "invite", child_id)["code"]
        def redeem():
            try:
                with main.transaction() as db:
                    owner = main.consume_code(db, code, "invite")
                    return main.new_device(db, "parent", owner)
            except HTTPException:
                return None
        with ThreadPoolExecutor(max_workers=2) as pool:
            results = list(pool.map(lambda _: redeem(), range(2)))
        parents = [x for x in results if x is not None]
        self.assertEqual(len(parents), 1)
        header = "Bearer " + parents[0]["token"]
        with self.assertRaises(HTTPException):
            with main.transaction() as db:
                main.authenticate(db, header, "child")
        with main.transaction() as db:
            self.assertEqual(main.authenticate(db, header)[1], "parent")
            db.execute("UPDATE devices SET revoked=1 WHERE child_id=?", (child_id,))
        with self.assertRaises(HTTPException):
            with main.transaction() as db:
                main.authenticate(db, header)

    def test_roster_is_scoped_and_excludes_revoked(self):
        with main.transaction() as db:
            child = main.new_device(db, "child")
            other = main.new_device(db, "child")
            child_id = main.authenticate(db, "Bearer " + child["token"])[0]
            other_id = main.authenticate(db, "Bearer " + other["token"])[0]
            parent = main.new_device(db, "parent", child_id)
            foreign = main.new_device(db, "parent", other_id)
            revoked = main.new_device(db, "parent", child_id)
            parent_id = main.authenticate(db, "Bearer " + parent["token"])[0]
            revoked_id = main.authenticate(db, "Bearer " + revoked["token"])[0]
            db.execute("UPDATE devices SET revoked=1 WHERE id=?", (revoked_id,))
            status = main.device_status(db, "Bearer " + child["token"])
            self.assertEqual(status, {"role": "child", "parents": 1,
                                      "parent_units": [{"id": parent_id, "allowed": True, "name": None}]})
            self.assertEqual(main.device_status(db, "Bearer " + parent["token"]), {"role": "parent"})
            self.assertEqual(main.device_status(db, "Bearer " + foreign["token"]), {"role": "parent"})
            self.assertEqual(main.device_status(db, "Bearer " + other["token"])["parents"], 1)
        with self.assertRaises(HTTPException):
            with main.transaction() as db:
                main.device_status(db, "Bearer " + revoked["token"])

    def test_pause_resume_and_ownership(self):
        with main.transaction() as db:
            child = main.new_device(db, "child")
            other = main.new_device(db, "child")
            header = "Bearer " + child["token"]
            child_id = main.authenticate(db, header)[0]
            parent = main.new_device(db, "parent", child_id)
            ph = "Bearer " + parent["token"]
            pid = main.authenticate(db, ph)[0]
            with self.assertRaises(HTTPException) as exc:
                main.set_parent_access(db, "Bearer " + other["token"], pid, False)
            self.assertEqual(exc.exception.status_code, 404)
            with self.assertRaises(HTTPException) as exc:
                main.set_parent_access(db, ph, pid, False)
            self.assertEqual(exc.exception.status_code, 403)
            main.set_parent_access(db, header, pid, False)
            self.assertEqual(main.device_status(db, header)["parent_units"],
                             [{"id": pid, "allowed": False, "name": None}])
            with self.assertRaises(HTTPException) as exc:
                main.authenticate(db, ph)
            self.assertEqual(exc.exception.status_code, 401)
            main.set_parent_access(db, header, pid, True)
            self.assertEqual(main.authenticate(db, ph)[0], pid)
            db.execute("UPDATE devices SET revoked=1 WHERE id=?", (pid,))
            with self.assertRaises(HTTPException):
                main.set_parent_access(db, header, pid, True)

    def test_existing_database_migration(self):
        import sqlite3
        with sqlite3.connect(main.DB) as db:
            db.execute("""CREATE TABLE devices (
                id TEXT PRIMARY KEY, role TEXT NOT NULL, child_id TEXT,
                token_hash TEXT UNIQUE NOT NULL, revoked INTEGER NOT NULL DEFAULT 0)""")
            token = "a" * 64
            db.execute("INSERT INTO devices VALUES (?,?,?,?,?)",
                       ("b"*32, "child", None, main.digest(token), 0))
        with main.transaction() as db:
            self.assertEqual(main.authenticate(db, "Bearer " + token)[1], "child")
            self.assertEqual(db.execute("SELECT allowed FROM devices").fetchone()[0], 1)

    def test_manage_and_leave(self):
        with main.transaction() as db:
            child = main.new_device(db, "child")
            other = main.new_device(db, "child")
            header = "Bearer " + child["token"]
            child_id = main.authenticate(db, header)[0]
            parent = main.new_device(db, "parent", child_id)
            second = main.new_device(db, "parent", child_id)
            ph = "Bearer " + parent["token"]
            pid = main.authenticate(db, ph)[0]
            sid = main.authenticate(db, "Bearer " + second["token"])[0]
            rename = {"id": pid, "action": "rename", "name": "Babička"}
            with self.assertRaises(HTTPException):
                main.manage_parent(db, "Bearer " + other["token"], rename)
            with self.assertRaises(HTTPException):
                main.manage_parent(db, ph, rename)
            main.manage_parent(db, header, rename)
            self.assertEqual(main.device_status(db, header)["parent_units"][0]["name"], "Babička")
            main.set_parent_access(db, header, pid, False)
            self.assertTrue(main.leave_parent(db, ph)["revoked"])
            self.assertTrue(main.leave_parent(db, ph)["revoked"])
            self.assertEqual(main.device_status(db, header)["parents"], 1)
            with self.assertRaises(HTTPException):
                main.authenticate(db, ph)
            with self.assertRaises(HTTPException):
                main.leave_parent(db, header)
            main.manage_parent(db, header, {"id": sid, "action": "remove"})
            self.assertEqual(main.device_status(db, header)["parents"], 0)
            with self.assertRaises(HTTPException):
                main.authenticate(db, "Bearer " + second["token"])

    def test_identity_mailbox_scope_expiry_and_pause(self):
        import time
        with main.transaction() as db:
            child = main.new_device(db, "child")
            other = main.new_device(db, "child")
            ch = "Bearer " + child["token"]
            cid = main.authenticate(db, ch)[0]
            oid = main.authenticate(db, "Bearer " + other["token"])[0]
            parent = main.new_device(db, "parent", cid)
            foreign = main.new_device(db, "parent", oid)
            ph = "Bearer " + parent["token"]
            fh = "Bearer " + foreign["token"]
            pid = main.authenticate(db, ph)[0]
            def offer(role, source, target):
                return {"role": role, "from": source*64, "to": target*64,
                        "nonce": "C"*64, "key": "YWJj", "offer": "YWJj",
                        "answer_for": None, "answer": None}
            c, p = offer("child", "A", "B"), offer("parent", "B", "A")
            self.assertIsNone(main.identity_exchange(db, ch, c)["peer"])
            self.assertIsNone(main.identity_exchange(db, fh, p)["peer"])
            self.assertIsNone(main.identity_exchange(db, ch, c)["peer"])
            self.assertEqual(main.identity_exchange(db, ph, p)["peer"], c)
            self.assertEqual(main.identity_exchange(db, ch, c)["peer"], p)
            with self.assertRaises(HTTPException):
                main.identity_exchange(db, ph, c)
            with self.assertRaises(HTTPException):
                main.identity_exchange(db, ph, dict(p, nonce="bad"))
            main.set_parent_access(db, ch, pid, False)
            self.assertIsNone(main.identity_exchange(db, ch, c)["peer"])
            with self.assertRaises(HTTPException):
                main.identity_exchange(db, ph, p)
            main.set_parent_access(db, ch, pid, True)
            db.execute("UPDATE identity_test SET expires=? WHERE sender=?", (int(time.time())-1,pid))
            self.assertIsNone(main.identity_exchange(db, ch, c)["peer"])
            main.identity_exchange(db, ph, p)
            main.leave_parent(db, ph)
            self.assertIsNone(main.identity_exchange(db, ch, c)["peer"])

    def test_tls_relay_scope_bytes_replay_pause_and_expiry(self):
        main.RELAY.clear()
        self.addCleanup(main.RELAY.clear)
        with main.transaction() as db:
            ch = "Bearer " + main.new_device(db, "child")["token"]
            cid = main.authenticate(db, ch)[0]
            other = "Bearer " + main.new_device(db, "child")["token"]
            oid = main.authenticate(db, other)[0]
            ph = "Bearer " + main.new_device(db, "parent", cid)["token"]
            pid = main.authenticate(db, ph)[0]
            fh = "Bearer " + main.new_device(db, "parent", oid)["token"]
            c = {"op": "join", "nonce": "C"*64, "from": "A"*64, "to": "B"*64}
            p = {"op": "join", "nonce": "D"*64, "from": "B"*64, "to": "A"*64}
            self.assertIsNone(main.relay_exchange(db, ch, c, 0)["session"])
            self.assertIsNone(main.relay_exchange(db, fh, p, 0)["session"])
            session = main.relay_exchange(db, ph, p, 0)["session"]
            self.assertIsNotNone(session)
            self.assertEqual(main.relay_exchange(db, ch, c, 0)["session"], session)
            def packet(nonce, seq, data=""):
                return {"op": "exchange", "nonce": nonce, "session": session, "seq": seq, "data": data}
            frame = packet(c["nonce"], 0, "AAEC/w==")
            self.assertEqual(main.relay_exchange(db, ch, frame, 1)["data"], "")
            self.assertEqual(main.relay_exchange(db, ph, packet(p["nonce"], 0), 1)["data"], "AAEC/w==")
            with self.assertRaises(HTTPException):
                main.relay_exchange(db, ch, frame, 1)
            with self.assertRaises(HTTPException):
                main.relay_exchange(db, fh, packet(p["nonce"], 1), 1)
            with self.assertRaises(HTTPException):
                main.relay_exchange(db, ch, packet(c["nonce"], 1, "!"*100), 1)
            main.set_parent_access(db, ch, pid, False)
            with self.assertRaises(HTTPException):
                main.relay_exchange(db, ph, packet(p["nonce"], 1), 2)
            with self.assertRaises(HTTPException):
                main.relay_exchange(db, ch, packet(c["nonce"], 1), 2)
            main.set_parent_access(db, ch, pid, True)
            with self.assertRaises(HTTPException):
                main.relay_exchange(db, ch, packet(c["nonce"], 1), 121)

    def test_audio_relay_isolated_and_bounded(self):
        import base64
        main.RELAY.clear()
        main.AUDIO_RELAY.clear()
        self.addCleanup(main.RELAY.clear)
        self.addCleanup(main.AUDIO_RELAY.clear)
        with main.transaction() as db:
            ch = "Bearer " + main.new_device(db, "child")["token"]
            cid = main.authenticate(db, ch)[0]
            ph = "Bearer " + main.new_device(db, "parent", cid)["token"]
            pid = main.authenticate(db, ph)[0]
            c = {"op": "join", "nonce": "C"*64, "from": "A"*64, "to": "B"*64}
            p = {"op": "join", "nonce": "D"*64, "from": "B"*64, "to": "A"*64}
            self.assertIsNone(main.relay_exchange(db, ch, c, 0, audio=True)["session"])
            self.assertIsNone(main.relay_exchange(db, ph, p, 0)["session"])
            session = main.relay_exchange(db, ph, p, 0, audio=True)["session"]
            self.assertIsNotNone(session)
            self.assertEqual(main.relay_exchange(db, ch, c, 0, audio=True)["session"], session)
            block = base64.b64encode(b"x" * main.RELAY_CHUNK).decode("ascii")
            def packet(nonce, seq, data=""):
                return {"op": "exchange", "nonce": nonce, "session": session, "seq": seq, "data": data}
            frame = packet(c["nonce"], 0, block)
            with self.assertRaises(HTTPException):
                main.relay_exchange(db, ch, frame, 1)
            main.relay_exchange(db, ch, frame, 1, audio=True)
            main.relay_exchange(db, ch, packet(c["nonce"], 1, block), 1, audio=True)
            with self.assertRaises(HTTPException) as exc:
                main.relay_exchange(db, ch, packet(c["nonce"], 2, block), 1, audio=True)
            self.assertEqual(exc.exception.status_code, 413)
            self.assertEqual(main.relay_exchange(db, ph, packet(p["nonce"], 0), 1, audio=True)["data"], block)
            main.relay_exchange(db, ch, packet(c["nonce"], 2, block), 1, audio=True)
            main.set_parent_access(db, ch, pid, False)
            with self.assertRaises(HTTPException):
                main.relay_exchange(db, ph, packet(p["nonce"], 1), 2, audio=True)
            with self.assertRaises(HTTPException):
                main.relay_exchange(db, ch, packet(c["nonce"], 3), 2, audio=True)
            main.set_parent_access(db, ch, pid, True)
            with self.assertRaises(HTTPException):
                main.relay_exchange(db, ch, packet(c["nonce"], 3), 121, audio=True)

    def test_audio_relay_longer_total_is_still_bounded(self):
        import base64
        main.AUDIO_RELAY.clear()
        self.addCleanup(main.AUDIO_RELAY.clear)
        with main.transaction() as db:
            ch = "Bearer " + main.new_device(db, "child")["token"]
            cid = main.authenticate(db, ch)[0]
            ph = "Bearer " + main.new_device(db, "parent", cid)["token"]
            c = {"op": "join", "nonce": "C"*64, "from": "A"*64, "to": "B"*64}
            p = {"op": "join", "nonce": "D"*64, "from": "B"*64, "to": "A"*64}
            main.relay_exchange(db, ch, c, 0, audio=True)
            session = main.relay_exchange(db, ph, p, 0, audio=True)["session"]
            block = base64.b64encode(b"x" * main.RELAY_CHUNK).decode("ascii")
            def packet(nonce, seq, data=""):
                return {"op": "exchange", "nonce": nonce, "session": session, "seq": seq, "data": data}
            for i in range(main.AUDIO_RELAY_TOTAL // main.RELAY_CHUNK):
                main.relay_exchange(db, ch, packet(c["nonce"], i, block), 1, audio=True)
                self.assertEqual(main.relay_exchange(db, ph, packet(p["nonce"], i), 1, audio=True)["data"], block)
            with self.assertRaises(HTTPException) as exc:
                main.relay_exchange(db, ch, packet(c["nonce"], main.AUDIO_RELAY_TOTAL // main.RELAY_CHUNK, block), 1, audio=True)
            self.assertEqual(exc.exception.status_code, 413)

    def test_continuous_relay_survives_old_limits_and_expires_when_idle(self):
        import base64
        main.STREAM_RELAY.clear()
        main.AUDIO_RELAY.clear()
        self.addCleanup(main.STREAM_RELAY.clear)
        self.addCleanup(main.AUDIO_RELAY.clear)
        with main.transaction() as db:
            ch = "Bearer " + main.new_device(db, "child")["token"]
            cid = main.authenticate(db, ch)[0]
            ph = "Bearer " + main.new_device(db, "parent", cid)["token"]
            pid = main.authenticate(db, ph)[0]
            c = {"op": "join", "nonce": "C"*64, "from": "A"*64, "to": "B"*64}
            p = {"op": "join", "nonce": "D"*64, "from": "B"*64, "to": "A"*64}
            def call(header, packet, now):
                return main.relay_exchange(db, header, packet, now, audio=True, continuous=True)
            self.assertIsNone(call(ch, c, 0)["session"])
            self.assertIsNone(main.relay_exchange(db, ph, p, 0, audio=True)["session"])
            session = call(ph, p, 0)["session"]
            self.assertIsNotNone(session)
            self.assertEqual(call(ch, c, 0)["session"], session)
            block = base64.b64encode(b"x" * main.RELAY_CHUNK).decode("ascii")
            def packet(nonce, seq, data=""):
                return {"op": "exchange", "nonce": nonce, "session": session, "seq": seq, "data": data}
            # More than 2 MiB and 120 seconds, while keeping both leases alive.
            for i in range(150):
                call(ch, packet(c["nonce"], i, block), i)
                self.assertEqual(call(ph, packet(p["nonce"], i), i)["data"], block)
            self.assertEqual(len(main.STREAM_RELAY[cid]["queue"]), 0)
            with self.assertRaises(HTTPException):
                call(ch, packet(c["nonce"], 149, block), 150)
            main.set_parent_access(db, ch, pid, False)
            with self.assertRaises(HTTPException):
                call(ph, packet(p["nonce"], 150), 150)
            with self.assertRaises(HTTPException):
                call(ch, packet(c["nonce"], 150, block), 150)
            main.set_parent_access(db, ch, pid, True)
            with self.assertRaises(HTTPException):
                call(ch, packet(c["nonce"], 150), 149 + main.STREAM_TTL)
            self.assertFalse(main.STREAM_RELAY)

    def test_continuous_relay_queue_and_rate_limits(self):
        import base64
        main.STREAM_RELAY.clear()
        self.addCleanup(main.STREAM_RELAY.clear)
        with main.transaction() as db:
            ch = "Bearer " + main.new_device(db, "child")["token"]
            cid = main.authenticate(db, ch)[0]
            ph = "Bearer " + main.new_device(db, "parent", cid)["token"]
            c = {"op": "join", "nonce": "C"*64, "from": "A"*64, "to": "B"*64}
            p = {"op": "join", "nonce": "D"*64, "from": "B"*64, "to": "A"*64}
            def call(header, packet, now=0):
                return main.relay_exchange(db, header, packet, now, audio=True, continuous=True)
            call(ch, c)
            session = call(ph, p)["session"]
            block = base64.b64encode(b"x" * main.RELAY_CHUNK).decode("ascii")
            def packet(nonce, seq, data=""):
                return {"op": "exchange", "nonce": nonce, "session": session, "seq": seq, "data": data}
            call(ch, packet(c["nonce"], 0, block))
            call(ch, packet(c["nonce"], 1, block))
            with self.assertRaises(HTTPException) as exc:
                call(ch, packet(c["nonce"], 2, block))
            self.assertEqual(exc.exception.status_code, 413)
            call(ph, packet(p["nonce"], 0))
            call(ph, packet(p["nonce"], 1))
            for i in range(2, main.STREAM_BYTE_BURST // main.RELAY_CHUNK):
                call(ch, packet(c["nonce"], i, block))
                call(ph, packet(p["nonce"], i))
            i = main.STREAM_BYTE_BURST // main.RELAY_CHUNK
            with self.assertRaises(HTTPException) as exc:
                call(ch, packet(c["nonce"], i, block))
            self.assertEqual(exc.exception.status_code, 429)
            call(ch, packet(c["nonce"], i, block), 1)
            call(ph, packet(p["nonce"], i), 1)
            for j in range(i + 1, i + main.STREAM_REQUEST_BURST):
                call(ch, packet(c["nonce"], j), 1)
            with self.assertRaises(HTTPException) as exc:
                call(ch, packet(c["nonce"], i + main.STREAM_REQUEST_BURST), 1)
            self.assertEqual(exc.exception.status_code, 429)

    def test_camera_relay_isolation_queue_total_and_revocation(self):
        import base64
        main.CAMERA_RELAY.clear()
        main.AUDIO_RELAY.clear()
        main.STREAM_RELAY.clear()
        for relay in (main.CAMERA_RELAY, main.AUDIO_RELAY, main.STREAM_RELAY):
            self.addCleanup(relay.clear)
        with main.transaction() as db:
            ch = "Bearer " + main.new_device(db, "child")["token"]
            cid = main.authenticate(db, ch)[0]
            ph = "Bearer " + main.new_device(db, "parent", cid)["token"]
            pid = main.authenticate(db, ph)[0]
            c = {"op": "join", "nonce": "C"*64, "from": "A"*64, "to": "B"*64}
            p = {"op": "join", "nonce": "D"*64, "from": "B"*64, "to": "A"*64}
            def call(header, packet, now=0):
                return main.relay_exchange(db, header, packet, now, camera=True)
            self.assertIsNone(call(ch, c)["session"])
            self.assertIsNone(main.relay_exchange(db, ph, p, 0, audio=True)["session"])
            self.assertIsNone(main.relay_exchange(db, ph, p, 0, audio=True, continuous=True)["session"])
            session = call(ph, p)["session"]
            self.assertIsNotNone(session)
            self.assertEqual(call(ch, c)["session"], session)
            block = base64.b64encode(b"x" * main.RELAY_CHUNK).decode("ascii")
            def packet(nonce, seq, data=""):
                return {"op": "exchange", "nonce": nonce, "session": session, "seq": seq, "data": data}
            frame = packet(c["nonce"], 0, block)
            with self.assertRaises(HTTPException):
                main.relay_exchange(db, ch, frame, 0, audio=True)
            call(ch, frame)
            call(ch, packet(c["nonce"], 1, block))
            with self.assertRaises(HTTPException) as exc:
                call(ch, packet(c["nonce"], 2, block))
            self.assertEqual(exc.exception.status_code, 413)
            self.assertEqual(call(ph, packet(p["nonce"], 0))["data"], block)
            self.assertEqual(call(ph, packet(p["nonce"], 1))["data"], block)
            with self.assertRaises(HTTPException):
                call(ch, frame)
            count = main.CAMERA_RELAY_TOTAL // main.RELAY_CHUNK
            for i in range(2, count):
                call(ch, packet(c["nonce"], i, block))
                self.assertEqual(call(ph, packet(p["nonce"], i))["data"], block)
            with self.assertRaises(HTTPException) as exc:
                call(ch, packet(c["nonce"], count, block))
            self.assertEqual(exc.exception.status_code, 413)
            main.set_parent_access(db, ch, pid, False)
            with self.assertRaises(HTTPException):
                call(ch, packet(c["nonce"], count))
            with self.assertRaises(HTTPException):
                call(ph, packet(p["nonce"], count))
            main.set_parent_access(db, ch, pid, True)
            with self.assertRaises(HTTPException):
                call(ch, packet(c["nonce"], count), main.RELAY_TTL)
            self.assertFalse(main.CAMERA_RELAY)

class CameraSocketTests(unittest.IsolatedAsyncioTestCase):
    async def test_binary_forwarding_and_cleanup(self):
        import asyncio
        original = main.DB
        with tempfile.TemporaryDirectory() as temp:
            main.DB = Path(temp) / "pairing.sqlite3"
            main.CAMERA_SOCKETS.clear()
            try:
                with main.transaction() as db:
                    ch = "Bearer " + main.new_device(db, "child")["token"]
                    cid = main.authenticate(db, ch)[0]
                    ph = "Bearer " + main.new_device(db, "parent", cid)["token"]
                class Socket:
                    def __init__(self, token, source, target):
                        self.headers = {"authorization": token, "x-obm-from": source,
                                        "x-obm-to": target}
                        self.inbox = asyncio.Queue()
                        self.outbox = asyncio.Queue()
                        self.accepted = asyncio.Event()
                    async def accept(self):
                        self.accepted.set()
                    async def receive(self):
                        return await self.inbox.get()
                    async def send_bytes(self, data):
                        await self.outbox.put(data)
                    async def close(self, code):
                        pass
                child = Socket(ch, "A"*64, "B"*64)
                parent = Socket(ph, "B"*64, "A"*64)
                tasks = [asyncio.create_task(main.camera_preview_ws(s)) for s in (child, parent)]
                try:
                    await asyncio.wait_for(child.accepted.wait(), 2)
                    await asyncio.wait_for(parent.accepted.wait(), 2)
                    for source, target in ((child, parent), (parent, child)):
                        data = bytes([23, 3, 3]) + b"opaque"
                        await source.inbox.put({"type": "websocket.receive", "bytes": data})
                        self.assertEqual(await asyncio.wait_for(target.outbox.get(), 2), data)
                    await child.inbox.put({"type": "websocket.disconnect"})
                    await asyncio.wait_for(asyncio.gather(*tasks), 4)
                    self.assertFalse(main.CAMERA_SOCKETS)
                finally:
                    for task in tasks:
                        task.cancel()
                    await asyncio.gather(*tasks, return_exceptions=True)
            finally:
                main.CAMERA_SOCKETS.clear()
                main.DB = original

if __name__ == "__main__":
    unittest.main()
