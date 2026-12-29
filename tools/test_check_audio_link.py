import unittest
from check_audio_link import check, request


class LinkTest(unittest.TestCase):
    def test_resume(self):
        def fetch(url, offset, tag):
            self.assertEqual(tag, '"v1"' if offset else None)
            return (206, {"ETag": '"v1"', "Content-Range": f"bytes {offset}-{offset+15}/42"},
                    b"1234ftyp12345678")
        self.assertIn("Resume looks possible", check("private", fetch))

    def test_redaction(self):
        for status, message in [(302, "Redirect"), (403, "denied"), (200, "Webpage")]:
            result = check("private", lambda *_: (status, {"Location": "private"}, b"<private>"))
            self.assertIn(message, result)
            self.assertNotIn("private", result)

    def test_weak_validator(self):
        result = check("private", lambda *_: (206, {"ETag": 'W/"1"', "Content-Range": "bytes 0-15/64"},
                                              b"1234ftyp12345678"))
        self.assertIn("Expect restart", result)

    def test_reject_insecure_and_userinfo(self):
        for url in ("http://example.org", "https://user@example.org"):
            with self.assertRaises(ValueError):
                request(url, 0)
