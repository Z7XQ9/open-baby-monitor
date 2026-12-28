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

if __name__ == "__main__":
    unittest.main()
