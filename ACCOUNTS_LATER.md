# Accounts on learnedayahs.com: what they still need

Signing in with an emailed code, and a list that follows its owner between browsers, was finished in December 2026 and held
back on 31 December. It waits here, on `later/accounts`. The other half is in the private AWS repository, on a branch of
the same name. Neither works without the other.

**Before they come back:**

- [ ] A daily limit for each person on saves and loads of the list (the AWS repository). The app should say so kindly when
      somebody meets it, and keep their changes for later.
- [ ] The Android app signs in to the same accounts and syncs the learned ayahs and pins. Google Play then wants a way to
      delete the account in the app and on a web page, and new Data safety answers.
- [ ] A contact address for people who cannot get a code. `PRIVACY.md` sends them to GitHub now.
- [ ] `PRIVACY.md` and `CHANGELOG.md` here are read again and given their new dates.
- [ ] The words of the sign-in pages in Urdu, Arabic and Indonesian are read by a fluent reader.

**Keep the branch up to date** by merging `dev` into it now and then: `git merge dev`.

**To bring them back**, merge this branch into `dev`. It holds a commit that undoes "Accounts on learnedayahs.com wait for
later: out of dev", so an ordinary merge brings everything back. Then delete this file. Merge and deploy together with
the AWS repository.
