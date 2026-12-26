# Moving the web app to AWS: the plan

**Status: a plan. Nothing here is built or deployed, and the scripts it names do not exist yet.**

The web app moves from GitHub Pages to our own domain as a static site (S3 behind CloudFront), then gains
accounts (Cognito) so that a learned list follows its owner between devices. The Android app joins the same
accounts later. It is deployed the way the owner's other projects are: CloudFormation stacks, put up by one
`deploy.sh` run in AWS CloudShell, with separate `dev` and `prod` copies.

## What it looks like

```
                      https://learnedayahs.com
                              |
                         CloudFront  (certificate, security headers)
                 /api/*  /          \  everything else
        API Gateway (HTTP API)       S3, private: the output of
        checks the Cognito token     server.py --export-static
                 |
        one Python Lambda ---- DynamoDB, one item per person
                 |
 web and Android sign in with Cognito (a code by email, no password)
```

Everything answers from one domain, so the pages keep calling `api/...` as they do now and no CORS is needed.
Recitation still streams from everyayah.com and Quran.com, straight to the browser. The student's voice, and
the lists of mistakes and words to check, still never leave the device.

| Stack | Holds | If deleted |
|---|---|---|
| `learned-ayahs-web-{env}` | Bucket, CloudFront, headers | Can be made again from the code |
| `learned-ayahs-accounts-{env}` | Cognito user pool, one client for the web and one for Android | **Retained: it is the user list** |
| `learned-ayahs-api-{env}` | HTTP API, Lambda, DynamoDB table with point-in-time recovery | **Table retained** |

Region `us-east-1`. The address of the Cognito pool contains the region, so an environment cannot move later.

## Stages

Each stage is useful by itself, and the next begins only when the one before has been checked.

### 1. The static site, on a CloudFront address

No domain and no accounts: the same app as on GitHub Pages, to prove the hosting.

- `infra/aws/web.yaml`, `infra/aws/deploy.sh`, and `infra/aws/deploy-policy.json` (the least the deploying identity needs).
- `deploy.sh` runs `server.py --export-static`, uploads it, and refreshes CloudFront. The export is 155 MB in
  191 files, 93 MB of which is the two listening models.
- How long browsers may keep things: `index.html` and `sw.js` are checked every time; `recite-models/` for a
  year, since a new model has a new path; the rest 5 minutes, because our file names carry no hash.
- The headers `server.py` sends (Content-Security-Policy above all) go in CloudFront's headers policy. GitHub
  Pages cannot send them, so this is a gain.
- The models go up before the pages that ask for them, and old ones are not deleted, or a visitor with an
  older page could not start Recite & review.

**Done when**, on the CloudFront address: the player, offline use, Recite & review, a video and a shared image
work in Chrome, on an Android phone, and in Safari on an iPhone.

### 2. Our domain

Buy the domain (Route 53), a certificate (ACM, in us-east-1), and point it at CloudFront.

- **Links:** the old address is in videos and images people have shared, as a QR code. It is one constant in
  each app (`VideoRequest.WEB_APP_URL`, `video/plan.js`); it also stands in the README files and the promo script.
- **Lists:** a browser keeps a list for one address only, so visitors would find an empty app at the new one.
  GitHub Pages therefore stays up, with a card: "We have moved. Take my list with me". It opens the new site
  with the learned ayahs and bookmarks after a `#` in the address, a part that browsers do not send to any
  server; the new site shows what it found and asks before adding it.
- Only later does the old site become that card alone. **It is never switched off**, because of the QR codes.

### 3. Accounts on the web

- **Sign-in:** an emailed code, with no password to forget or to leak. Continue with Google can come later.
- **It stays optional.** Everything works without an account, as today. On first sign-in the list in the
  browser is added to the account's: nothing marked is ever lost by signing in.
- **What is kept:** what `server.py` keeps now, namely the learned list, bookmarks, settings and place, plus
  the email in Cognito. Nothing about recitation or mistakes.
- **The API** keeps today's contract: `GET /api/health`, and `GET` and `PUT /api/data` with `changes` (only
  what was added or removed). That is what lets two devices save to one account without undoing each other.
  The write is conditional on the item's `revision` and tried again, in place of today's database transaction.
- **Delete my account** removes the item and the Cognito user, from the site itself.
- **Changes in the web app:** `services/api.js` sends the token, `views/account.js` asks for an email and a
  code, `api/health` answers `audioProxy: false`, and `views/video.js` must look at `audioProxy` as the player
  does (today it takes any server for one that relays audio). The admin page is not carried over: the Cognito
  console does that job. `server.py` keeps working for self-hosting.
- **Email:** Cognito's own sender stops at 50 a day, so real use needs Amazon SES with our domain, and
  AWS's approval to write to anyone. Ask early.

### 4. Accounts on Android

Yes, the same Cognito pool serves both apps: one account, one list. The app gets its own client id in that pool
and uses the same `/api/data`.

- Marking works offline, and changes are sent when there is a connection.
- Tokens are kept out of backups, as the lists of mistakes are.
- **Google Play asks for more once an app has accounts:** a way to delete the account in the app and on a
  web page, a privacy policy that says so, and new Data safety answers (email and app activity are collected).

## Deploying, in CloudShell

The repository is public, so CloudShell fetches it by itself and there is no zip to upload. Python, which the
export needs, is already there.

```bash
git clone --depth 1 --branch main https://github.com/aq106ai/learned-ayahs.git
cd learned-ayahs/infra/aws
bash deploy.sh --environment dev --dry-run     # says what it would do, and in which account
bash deploy.sh --environment dev
bash deploy.sh --environment prod --yes --budget-email you@example.com
```

Later releases are `git pull` and the last line. The script builds the export in `/tmp`, because CloudShell's
home folder holds only 1 GB. `prod` needs `--yes`. `--no-api` stops after the site, for stages 1 and 2.

To go back: check out the release before and run the same line. The bucket keeps old versions for 30 days.

## What it costs

| | Free each month | Then |
|---|---|---|
| Domain | none | about $12-15 a year, plus $0.50 a month for its DNS zone |
| CloudFront | 1 TB and 10 million requests | about $0.085 a GB |
| Cognito | 10,000 people who sign in | about $0.015 each |
| Lambda, DynamoDB, S3, API Gateway | little or nothing at our size | cents |

So about **$20 a year** until the app is popular. The free amounts are shared by everything in one AWS
account, other projects included. **The listening model is what could cost money**: the first Recite & review
downloads 25 MB on a phone and 68 MB on a computer, with about 16 MB of engine, so 1 TB is roughly 24,000 first
uses on phones or 12,000 on computers. The browser keeps it afterwards. A budget alarm goes on from the first deploy.

These are approximate, as of 26 December 2026; check them before relying on them:
[Cognito](https://aws.amazon.com/cognito/pricing/),
[CloudFront](https://aws.amazon.com/cloudfront/pricing/),
[CloudShell limits](https://docs.aws.amazon.com/general/latest/gr/cloudshell.html).

## Decided, and still open

- **Domain:** learnedayahs.com, once the owner has bought it.
- **AWS account:** the one the owner's other projects use, in stacks of its own.
- **Open: the repository.** This plan assumes that it stays public. The released Android app downloads its nature photos and
  the listening model from this repository without signing in, so making it private would stop the photos, and leave the model only its makers' copy. What
  is particular to our AWS account (its number, email addresses, keys) is never committed: `deploy.sh` reads it
  in CloudShell.
- **Open: sign-in.** A code by email, as recommended here, or passwords as well.

Not decided here: moving the Android app's model download from GitHub to the new site. It works as it is, and the
new site could be its second source.
