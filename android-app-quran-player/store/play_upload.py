"""Update a Google Play listing by script: only the texts and pictures that differ.

    python play_upload.py                      check the files here, no network
    python play_upload.py KEY.json             show old against new, change nothing
    python play_upload.py KEY.json --send      show it again, ask, then change it
    python play_upload.py KEY.json --restore COPY.zip [--send]     go back

In AWS CloudShell no key is needed: --key-param NAME in place of KEY.json reads
the keyless Google sign-in that billing already uses from SSM. It needs:
python3 -m pip install --user google-auth requests boto3

--only texts or --only pictures, and --lang en-US, narrow it down.

play-app.json, beside this file, names the app and where its texts are. What is
on Play and the same here is left alone, and so is everything this file does not
know, such as the video, the category and the forms. Before anything else, a copy
of the listing goes to ~/play-backups/: every text, and the pictures that would go.

KEY.json is a Google Cloud service account's key. Whichever sign-in it is, that
service account needs "Manage store presence" for the app in Play Console > Users
and permissions. Nothing here prints the key or the token made from it.

--send changes the listing only: no build, no release. The changes wait in
Play Console > Publishing overview until they are sent for review there. If
Play says it sends changes for review by itself, nothing is changed until the
run is repeated with --send --review. A review already under way is never
cancelled: Play refuses the change instead, and it can be sent once that is over.

The two apps use the same copy of this file. test_play_upload.py tries it against
a stand-in for Play.
"""
import argparse
import base64
import difflib
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
APP = json.loads((HERE / "play-app.json").read_text(encoding="utf-8"))
PACKAGE = APP["package"]
API = "https://androidpublisher.googleapis.com"
SCOPE = "https://www.googleapis.com/auth/androidpublisher"
COPIES = Path.home() / "play-backups"
FIELDS = {"title": ("App name", 30), "shortDescription": ("Short description", 80), "fullDescription": ("Full description", 4000)}
KINDS = {"featureGraphic": "Feature graphic", "phoneScreenshots": "Phone screenshots",
         "sevenInchScreenshots": "7-inch tablet screenshots", "tenInchScreenshots": "10-inch tablet screenshots"}

# For a listing kept in listing.md and text/*.md: text file, pictures folder, the
# Play languages it may go to (the first is the one --add adds).
LANGS = [
    (None, "", ["en-US"]),
    ("ar", "ar", ["ar"]),
    ("de-DE", "de", ["de-DE"]),
    ("es-419", "es", ["es-419", "es-ES", "es-US"]),
    ("fr-FR", "fr", ["fr-FR", "fr-CA"]),
    ("id", "id", ["id"]),
    ("ja-JP", "ja", ["ja-JP"]),
    ("ko-KR", "ko", ["ko-KR"]),
    ("pt-BR", "pt", ["pt-BR", "pt-PT"]),
    ("zh-CN", "zh-CN", ["zh-CN"]),
    ("zh-TW", "zh-Hant", ["zh-TW", "zh-HK"]),
]
IMAGES = [
    ("featureGraphic", "feature-1024x500.png"),
    ("phoneScreenshots", "phone-*.png"),
    ("sevenInchScreenshots", "tablet7-*.png"),
    ("tenInchScreenshots", "tablet10-*.png"),
]


def section(text, heading):
    m = re.search(r"^## " + heading + r"[^\n]*\n(.*?)(?=^## |\Z)", text, re.M | re.S)
    if not m:
        raise SystemExit(f"no '## {heading}' section")
    return m.group(1).strip()


def from_markdown():
    for name, folder, codes in LANGS:
        text = (HERE / (f"text/{name}.md" if name else "listing.md")).read_text(encoding="utf-8")
        yield (codes, {k: section(text, label) for k, (label, _) in FIELDS.items()},
               {kind: sorted((HERE / folder).glob(pattern)) for kind, pattern in IMAGES})


def from_fastlane(root):
    """The layout that fastlane supply and F-Droid read: a folder for each language."""
    names = {"title": "title.txt", "shortDescription": "short_description.txt", "fullDescription": "full_description.txt"}
    for d in sorted(p for p in root.iterdir() if p.is_dir()):
        yield ([d.name], {k: (d / f).read_text(encoding="utf-8").strip() for k, f in names.items()},
               {kind: sorted((d / "images").glob("featureGraphic.png" if kind == "featureGraphic" else f"{kind}/*.png")) for kind in KINDS})


def load():
    """Every language's texts and picture files, checked against Play's limits."""
    out, bad = [], []
    for codes, texts, images in from_fastlane(HERE / APP["fastlane"]) if "fastlane" in APP else from_markdown():
        for k, v in texts.items():
            if not v or len(v) > FIELDS[k][1]:
                bad.append(f"{codes[0]}: {k} has {len(v)} characters, the limit is {FIELDS[k][1]}")
        for kind, files in images.items():
            least, most = (1, 1) if kind == "featureGraphic" else (2, 8)
            if not least <= len(files) <= most:
                bad.append(f"{codes[0]}: {len(files)} pictures for {KINDS[kind].lower()}, expected {least} to {most}")
        out.append((codes, texts, images))
    if bad:
        raise SystemExit("Not ready:\n  " + "\n  ".join(bad))
    return out


def openssl():
    found = shutil.which("openssl")
    for p in (r"C:\Program Files\Git\mingw64\bin\openssl.exe", r"C:\Program Files\Git\usr\bin\openssl.exe"):
        if not found and Path(p).exists():
            found = p
    if not found:
        raise SystemExit("openssl was not found; it comes with Git for Windows.")
    return found


def sign(private_key, message):
    # openssl reads the key from a file: ours alone, and gone right after.
    with tempfile.TemporaryDirectory() as d:
        k = Path(d) / "k.pem"
        k.write_text(private_key)
        return subprocess.run([openssl(), "dgst", "-sha256", "-sign", str(k)],
                              input=message, capture_output=True, check=True).stdout


def token(key):
    b64 = lambda b: base64.urlsafe_b64encode(b).rstrip(b"=")
    now = int(time.time())
    head = b64(json.dumps({"alg": "RS256", "typ": "JWT"}).encode())
    claims = b64(json.dumps({"iss": key["client_email"], "scope": SCOPE, "aud": "https://oauth2.googleapis.com/token",
                             "iat": now, "exp": now + 3600}).encode())
    jwt = head + b"." + claims
    jwt += b"." + b64(sign(key["private_key"], jwt))
    body = urllib.parse.urlencode({"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": jwt.decode()}).encode()
    with urllib.request.urlopen("https://oauth2.googleapis.com/token", body, timeout=30) as r:
        return json.load(r)["access_token"]


def cloudshell_token(param):
    """Sign in as billing does: AWS vouches for this shell, and no key exists."""
    import boto3
    session = boto3.Session()
    value = session.client("ssm").get_parameter(Name=param, WithDecryption=True)["Parameter"]["Value"]
    info = json.loads(value)
    if info.get("type") == "service_account":
        return token(info)
    from google.auth import aws
    from google.auth.transport.requests import Request
    # google-auth reads the AWS session from these; CloudShell keeps it elsewhere.
    c = session.get_credentials().get_frozen_credentials()
    os.environ.update(AWS_ACCESS_KEY_ID=c.access_key, AWS_SECRET_ACCESS_KEY=c.secret_key, AWS_REGION=session.region_name or "us-east-1")
    if c.token:
        os.environ["AWS_SESSION_TOKEN"] = c.token
    creds = aws.Credentials.from_info(info, scopes=[SCOPE])
    creds.refresh(Request())
    return creds.token


class Refused(Exception):
    def __init__(self, why, status=0):
        super().__init__(why)
        self.status = status


def caller(access):
    def call(method, path, body=None, upload=None):
        base = API + ("/upload" if upload else "") + f"/androidpublisher/v3/applications/{PACKAGE}/edits"
        data = upload if upload else (json.dumps(body).encode() if body is not None else None)
        req = urllib.request.Request(base + path, data=data, method=method, headers={
            "Authorization": "Bearer " + access,
            "Content-Type": "image/png" if upload else "application/json",
        })
        if data is None and method == "POST":
            req.add_header("Content-Length", "0")
        try:
            with urllib.request.urlopen(req, timeout=120) as r:
                raw = r.read()
                return json.loads(raw) if raw else {}
        except urllib.error.HTTPError as e:
            try:
                why = json.load(e)["error"]["message"]
            except Exception:
                why = f"HTTP {e.code}"
            raise Refused(why, e.code) from None
    return call


def plain(text):
    return (text or "").replace("\r\n", "\n").strip()


def sha(data):
    return hashlib.sha256(data).hexdigest()


def is_png(data):
    return data[:8] == b"\x89PNG\r\n\x1a\n"


def picture(image):
    """A picture on Play as (its bytes, whether they are the very ones uploaded), or None."""
    url = image.get("url", "")
    host = urllib.parse.urlsplit(url).hostname or ""
    if not url.startswith("https://") or not host.endswith((".googleusercontent.com", ".ggpht.com")):
        return None
    best = None
    # Play gives the address of a preview; =s0 asks for it at full size. No sign-in goes along.
    for u in (re.sub(r"=[^=/]*$", "", url) + "=s0", url):
        try:
            with urllib.request.urlopen(u, timeout=60) as r:
                data = r.read()
        except OSError:
            continue
        if sha(data) == image.get("sha256"):
            return data, True
        if data and (best is None or len(data) > len(best)):
            best = data
    return (best, False) if best else None


def compare(langs, live, call, edit, a):
    """What differs: [(language, texts to change, {kind: (pictures on Play, new pictures)}, new to Play)]."""
    out = []
    for codes, texts, images in langs:
        here = [c for c in codes if c in live]
        if not here:
            print(f"  {codes[0]} is not on Play" + (": it would be added." if a.add else ", left out. --add adds it."))
        for code in here or (codes[:1] if a.add else []):
            if a.lang and code not in a.lang:
                continue
            now = live.get(code, {})
            words = {k: v for k, v in texts.items() if plain(now.get(k)) != plain(v)} if a.only != "pictures" else {}
            shots = {}
            for kind, new in images.items() if a.only != "texts" else []:
                old = call("GET", f"{edit}/listings/{code}/{kind}").get("images", []) if here else []
                if [i.get("sha256") for i in old] != [sha(f) for f in new]:
                    shots[kind] = (old, new)
            if words or shots or not here:
                out.append((code, texts if not here else words, shots, not here))
    return out


def show(changes, live):
    for code, words, shots, _ in changes:
        for k, new in words.items():
            old = plain(live.get(code, {}).get(k))
            print(f"\n{code}, {FIELDS[k][0]}: {len(old)} characters now, {len(new)} after, of {FIELDS[k][1]}")
            for line in list(difflib.unified_diff(old.split("\n"), plain(new).split("\n"), lineterm="", n=0))[2:]:
                if not line.startswith("@@") and line[1:].strip():
                    print(f"  {'NOW  ' if line[0] == '-' else 'AFTER'} {line[1:]}")
        for kind, (old, new) in shots.items():
            had = {i.get("sha256") for i in old}
            fresh = sum(sha(f) not in had for f in new)
            print(f"\n{code}, {KINDS[kind]}: {len(old)} on Play now, {len(new)} after, {fresh} of them new"
                  + ("" if len(new) == 1 else ". The set is sent again whole, so the order holds."))


def keep_copy(live, changes):
    """The listing as it is, in a zip that --restore reads. Returns (path, what could not be copied)."""
    COPIES.mkdir(parents=True, exist_ok=True)
    path = COPIES / f"{PACKAGE}-{time.strftime('%Y%m%d-%H%M%S')}.zip"
    lost, close, record = [], 0, {}
    with zipfile.ZipFile(path, "w") as z:
        for code, _, shots, _ in changes:
            for kind, (old, _) in shots.items():
                names = []
                for n, image in enumerate(old, 1):
                    got = picture(image)
                    if not got:
                        lost.append(f"{code}, {KINDS[kind]}, number {n}")
                        continue
                    close += not got[1]
                    names.append(f"{code}/{kind}/{n:02d}.{'png' if is_png(got[0]) else 'jpg'}")
                    z.writestr(names[-1], got[0])
                record.setdefault(code, {})[kind] = {"files": names, "sha256": [i.get("sha256") for i in old]}
        z.writestr("listing.json", json.dumps({"package": PACKAGE, "listings": live, "images": record}, ensure_ascii=False, indent=1))
    print(f"\nA copy of the listing as it is now: {path}")
    if close:
        print(f"  {close} pictures in it are Google's own copies, not byte for byte the files once uploaded.")
    return path, lost


def from_copy(path):
    """A kept copy, in the shape load() gives. Pictures that were not going to change are not in it."""
    with zipfile.ZipFile(path) as z:
        d = json.loads(z.read("listing.json"))
        if d["package"] != PACKAGE:
            raise SystemExit(f"That copy is of {d['package']}, not of {PACKAGE}.")
        return [([code], {k: plain(x.get(k)) for k in FIELDS},
                 {kind: [z.read(f) for f in i["files"]] for kind, i in d["images"].get(code, {}).items() if i["files"]})
                for code, x in d["listings"].items()]


def put(changes, call, edit):
    for code, words, shots, new in changes:
        print(f"  {code}", end="", flush=True)
        if words:
            # PATCH keeps what is not named here, such as the video.
            call("PUT" if new else "PATCH", f"{edit}/listings/{code}", {"language": code, **words})
        for kind, (_, files) in shots.items():
            call("DELETE", f"{edit}/listings/{code}/{kind}")
            for f in files:
                call("POST", f"{edit}/listings/{code}/{kind}?uploadType=media", upload=f)
        print(", done")


def sure():
    try:
        return input("\nType yes to change it on Play: ").strip().lower() == "yes"
    except EOFError:
        return False


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("key", nargs="?")
    ap.add_argument("--key-param", help="in AWS CloudShell: the SSM name of the Play sign-in")
    ap.add_argument("--send", action="store_true")
    ap.add_argument("--yes", action="store_true", help="with --send: do not ask")
    ap.add_argument("--review", action="store_true", help="let Play send the changes for review by itself")
    ap.add_argument("--only", choices=["texts", "pictures"])
    ap.add_argument("--lang", action="append", help="only this Play language; can be repeated")
    ap.add_argument("--add", action="store_true", help="add the languages that Play does not have yet")
    ap.add_argument("--restore", metavar="COPY.zip", help="put back a copy from ~/play-backups/")
    ap.add_argument("--no-picture-copy", action="store_true", help="go on when a picture on Play cannot be copied first")
    a = ap.parse_args(argv)
    if a.restore:
        langs = from_copy(a.restore)
        print(f"{APP['name']}: going back to {a.restore}")
    else:
        langs = [(codes, texts, {k: [f.read_bytes() for f in files] for k, files in images.items()}) for codes, texts, images in load()]
        print(f"{APP['name']}: the files are ready, {len(langs)} languages and {sum(len(f) for _, _, im in langs for f in im.values())} pictures.")
    if not a.key and not a.key_param:
        return
    call = caller(cloudshell_token(a.key_param) if a.key_param else token(json.loads(Path(a.key).read_text(encoding="utf-8"))))
    edit = None
    done = False
    try:
        edit = "/" + call("POST", "", {})["id"]
        live = {x["language"]: x for x in call("GET", f"{edit}/listings").get("listings", [])}
        print("On Play now: " + ", ".join(sorted(live)))
        changes = compare(langs, live, call, edit, a)
        if not changes:
            print("Nothing differs. Nothing was changed.")
            return
        show(changes, live)
        print("\nEverything else stays as it is.")
        _, lost = keep_copy(live, changes)
        if lost:
            print("  Not in it, because Google did not hand them out: " + "; ".join(lost))
        if not a.send:
            print("Nothing was changed. The same command with --send changes it.")
            return
        if lost and not a.no_picture_copy:
            print("Nothing was changed. Save those pictures from Play Console first, then add --no-picture-copy.")
            return
        if not a.yes and not sure():
            print("Nothing was changed.")
            return
        put(changes, call, edit)
        call("POST", f"{edit}:validate")
        call("POST", f"{edit}:commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW"
             + ("" if a.review else "&changesNotSentForReview=true"))
        done = True
        print("Saved on Play." + (" Play reviews it now." if a.review else " Send it from Play Console > Publishing overview."))
    except Refused as e:
        msg = str(e)
        if "changesNotSentForReview" in msg:
            msg += "\nPlay sends this app's changes for review by itself. Run again with --send --review if that is fine."
        elif e.status in (401, 403, 404):
            msg += (f"\nThe sign-in may lack access to {PACKAGE}. Play Console > Users and permissions > the service account"
                    "\n> App permissions: add this app, with Manage store presence. It can take a while to work.")
        raise SystemExit(f"\nPlay refused: {msg}\nNothing was changed.")
    finally:
        if edit and not done:
            try:
                call("DELETE", edit)
            except Exception:
                pass  # An edit that is never committed changes nothing, and expires.


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
