# CLAUDE.md

**Never push or merge to `main`, `master`, `prod` or `production`, in any way.** They change only through a pull request
that the owner opens and merges on GitHub. Work on a branch, and merge into `dev` when asked to.

In a new clone, turn on the check that stops such a push: `cp .githooks/pre-push .git/hooks/pre-push`.
Its tests: `node --test .githooks/protect-main.test.mjs`.

Each app has its own guide: [`android-app-quran-player/CLAUDE.md`](android-app-quran-player/CLAUDE.md) and
[`web-app/CLAUDE.md`](web-app/CLAUDE.md).
