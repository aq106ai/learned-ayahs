"""play_upload.py against a stand-in for Google Play. No network, no sign-in.

    python -m unittest test_play_upload        (in this folder)
"""
import contextlib
import hashlib
import io
import json
import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from unittest import mock

sys.dont_write_bytecode = True
import play_upload as pu

SECRET = "ya29.never-print-me"
PNG = b"\x89PNG\r\n\x1a\n"


class Play(BaseHTTPRequestHandler):
    """The few calls the script makes: a draft (an edit) that only a commit makes real."""

    def log_message(self, *_):
        pass

    def answer(self, body=None, status=200):
        raw = json.dumps(body if body is not None else {}).encode()
        self.send_response(status)
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def handle_call(self):
        s = self.server
        data = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        path, _, query = self.path.partition("?")
        s.calls.append((self.command, path.split("/edits", 1)[1], query, data))
        assert self.headers["Authorization"] == "Bearer " + SECRET
        if s.refuse:
            return self.answer({"error": {"message": s.refuse[1]}}, s.refuse[0])
        parts = path.split("/edits", 1)[1].strip("/").split("/")
        if parts == [""]:
            s.draft = json.loads(json.dumps(s.live))
            return self.answer({"id": "e1"})
        if parts == ["e1"] and self.command == "DELETE":
            s.draft = None
            return self.answer()
        if parts == ["e1:validate"]:
            return self.answer()
        if parts == ["e1:commit"]:
            if s.no_commit:
                return self.answer({"error": {"message": s.no_commit}}, 400)
            s.live, s.draft = s.draft, None
            return self.answer()
        texts, pictures = s.draft["texts"], s.draft["pictures"]
        if parts[1:] == ["listings"]:
            return self.answer({"listings": [{"language": k, **v} for k, v in texts.items()]})
        code = parts[2]
        if len(parts) == 3:
            body = json.loads(data)
            body.pop("language")
            texts[code] = body if self.command == "PUT" else {**texts[code], **body}
            return self.answer()
        shots = pictures.setdefault(code, {}).setdefault(parts[3], [])
        if self.command == "GET":
            return self.answer({"images": [{"id": h, "sha256": h, "url": f"https://play-lh.googleusercontent.com/{h}"} for h in shots]})
        if self.command == "DELETE":
            shots.clear()
        else:
            h = hashlib.sha256(data).hexdigest()
            s.files[h] = data
            shots.append(h)
        return self.answer()

    do_GET = do_POST = do_PUT = do_PATCH = do_DELETE = handle_call


class PlayUpload(unittest.TestCase):
    def setUp(self):
        self.play = ThreadingHTTPServer(("127.0.0.1", 0), Play)
        self.play.calls, self.play.files, self.play.draft = [], {}, None
        self.play.refuse = self.play.no_commit = None
        threading.Thread(target=self.play.serve_forever, daemon=True).start()
        self.addCleanup(self.play.server_close)
        self.addCleanup(self.play.shutdown)
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.dir = Path(tmp.name)
        (self.dir / "key.json").write_text("{}")
        self.new = {k: [PNG + f"{k}{n}".encode() for n in range(1 if k == "featureGraphic" else 3)] for k in pu.KINDS}
        self.langs = [(["en-US"], {"title": "App", "shortDescription": "Short", "fullDescription": "One\nTwo, new\nThree"}, self.new),
                      (["es-419", "es-ES"], {"title": "App", "shortDescription": "Corto", "fullDescription": "Uno"}, self.new)]
        # Play has: one line and one picture of the English listing older, the Spanish one the same.
        same = {k: [self.keep(b) for b in v] for k, v in self.new.items()}
        old = json.loads(json.dumps(same))
        old["phoneScreenshots"][1] = self.keep(PNG + b"old")
        self.play.live = {"texts": {"en-US": {"title": "App", "shortDescription": "Short", "fullDescription": "One\r\nTwo, old\nThree\n", "video": "https://v"},
                                    "es-ES": {"title": "App", "shortDescription": "Corto", "fullDescription": "Uno", "video": ""}},
                          "pictures": {"en-US": old, "es-ES": same}}
        self.before = json.dumps(self.play.live)
        port = self.play.server_address[1]
        self.lost_pictures = False
        real = pu.urllib.request.urlopen

        def urlopen(req, *args, **kw):
            url = req if isinstance(req, str) else req.full_url
            if "googleusercontent" in url:
                assert isinstance(req, str), "a picture is fetched with no sign-in"
                if self.lost_pictures:
                    raise OSError("gone")
                return io.BytesIO(self.play.files[url.rsplit("/", 1)[1].split("=")[0]])
            return real(req, *args, **kw)

        class Shot:
            def __init__(self, data):
                self.data = data

            def read_bytes(self):
                return self.data

        langs = [(c, t, {k: [Shot(b) for b in v] for k, v in im.items()}) for c, t, im in self.langs]
        for name, value in (("API", f"http://127.0.0.1:{port}"), ("COPIES", self.dir / "copies"), ("load", lambda: langs), ("token", lambda key: SECRET)):
            p = mock.patch.object(pu, name, value)
            p.start()
            self.addCleanup(p.stop)
        p = mock.patch.object(pu.urllib.request, "urlopen", urlopen)
        p.start()
        self.addCleanup(p.stop)

    def keep(self, data):
        h = hashlib.sha256(data).hexdigest()
        self.play.files[h] = data
        return h

    def run_it(self, *args, says=None):
        out = io.StringIO()
        with contextlib.redirect_stdout(out), mock.patch("builtins.input", side_effect=EOFError if says is None else [says]):
            try:
                pu.main([str(self.dir / "key.json"), *args])
            except SystemExit as e:
                out.write(str(e))
        self.assertNotIn(SECRET, out.getvalue())
        return out.getvalue()

    def writes(self):
        return [(m, p) for m, p, _, _ in self.play.calls if m != "GET" and p not in ("", "/e1")]

    def copy(self):
        return str(sorted((self.dir / "copies").glob("*.zip"))[0])

    def test_a_preview_shows_old_and_new_and_changes_nothing(self):
        out = self.run_it()
        self.assertIn("NOW   Two, old", out)
        self.assertIn("AFTER Two, new", out)
        self.assertNotIn("Three", out)
        self.assertIn("Phone screenshots: 3 on Play now, 3 after, 1 of them new", out)
        self.assertNotIn("es-ES,", out)
        self.assertEqual(self.writes(), [])
        self.assertEqual(json.dumps(self.play.live), self.before)
        self.assertTrue(Path(self.copy()).exists())

    def test_send_changes_only_what_differs(self):
        out = self.run_it("--send", says="yes")
        self.assertIn("Saved on Play. Send it from Play Console", out)
        self.assertEqual(self.writes(), [
            ("PATCH", "/e1/listings/en-US"), ("DELETE", "/e1/listings/en-US/phoneScreenshots"),
            *[("POST", "/e1/listings/en-US/phoneScreenshots")] * 3, ("POST", "/e1:validate"), ("POST", "/e1:commit")])
        patch = next(json.loads(d) for m, _, _, d in self.play.calls if m == "PATCH")
        self.assertEqual(patch, {"language": "en-US", "fullDescription": "One\nTwo, new\nThree"})
        self.assertEqual(self.play.live["texts"]["en-US"]["video"], "https://v")
        self.assertEqual(self.play.live["pictures"]["en-US"]["phoneScreenshots"], [hashlib.sha256(b).hexdigest() for b in self.new["phoneScreenshots"]])
        commit = next(q for _, p, q, _ in self.play.calls if p.endswith(":commit"))
        self.assertEqual(commit, "changesInReviewBehavior=ERROR_IF_IN_REVIEW&changesNotSentForReview=true")
        self.assertIn("Nothing differs", self.run_it())

    def test_anything_but_yes_changes_nothing(self):
        for says in ("no", "", None):
            self.assertIn("Nothing was changed.", self.run_it("--send", says=says))
        self.assertEqual(self.writes(), [])

    def test_the_copy_puts_it_all_back(self):
        self.run_it("--send", "--yes")
        self.assertNotEqual(json.dumps(self.play.live), self.before)
        out = self.run_it("--restore", self.copy(), "--send", says="yes")
        self.assertIn("Saved on Play", out)
        was = json.loads(self.before)
        was["texts"]["en-US"]["fullDescription"] = pu.plain(was["texts"]["en-US"]["fullDescription"])
        self.assertEqual(self.play.live, was)

    def test_a_copy_of_another_app_is_not_put_back(self):
        self.run_it()
        with mock.patch.object(pu, "PACKAGE", "other.app"):
            self.assertIn("not of other.app", self.run_it("--restore", self.copy(), "--send", "--yes"))
        self.assertEqual(self.writes(), [])

    def test_no_picture_goes_without_a_copy(self):
        self.lost_pictures = True
        self.assertIn("Phone screenshots, number 2", self.run_it("--send", "--yes"))
        self.assertEqual(self.writes(), [])
        self.run_it("--send", "--yes", "--only", "texts")
        self.assertEqual([m for m, _ in self.writes()], ["PATCH", "POST", "POST"])

    def test_only_and_lang(self):
        self.assertNotIn("screenshots:", self.run_it("--only", "texts"))
        self.assertNotIn("Full description:", self.run_it("--only", "pictures"))
        self.assertIn("Nothing differs", self.run_it("--lang", "es-ES"))

    def test_a_language_play_lacks_is_added_only_when_asked(self):
        del self.play.live["texts"]["es-ES"]
        self.assertIn("es-419 is not on Play, left out", self.run_it("--send", "--yes"))
        self.assertNotIn("es-419", self.play.live["texts"])
        self.run_it("--send", "--yes", "--add")
        self.assertEqual(self.play.live["texts"]["es-419"]["fullDescription"], "Uno")
        self.assertEqual(len(self.play.live["pictures"]["es-419"]["tenInchScreenshots"]), 3)

    def test_play_says_no(self):
        self.play.refuse = (403, "The caller does not have permission")
        out = self.run_it("--send", "--yes")
        self.assertIn("Manage store presence", out)
        self.assertIn("Nothing was changed.", out)
        self.play.refuse, self.play.no_commit = None, "Set changesNotSentForReview to false"
        out = self.run_it("--send", "--yes")
        self.assertIn("--send --review", out)
        self.assertEqual(json.dumps(self.play.live), self.before)


class Files(unittest.TestCase):
    def test_the_files_here_are_ready(self):
        for codes, texts, images in pu.load():
            self.assertEqual(set(images), set(pu.KINDS), codes)


if __name__ == "__main__":
    unittest.main()
