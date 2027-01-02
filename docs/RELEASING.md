# Releasing

Pushing a tag such as `v1.5.1` does the rest: the tests run, the APK is built and signed, and a release with patch notes is published. Phones with Raku find it within a day.

## Once: the signing key

Android installs an update only over an app signed with the same key. **If the key is lost, everyone has to uninstall and start over.** Keep the `.jks` file and its password in two safe
places, and never in the repository.

```
keytool -genkeypair -v -keystore notifguard-release.jks -alias notifguard -keyalg RSA -keysize 4096 -validity 10000
```

GitHub keeps them under Settings, Environments, `release`, Environment secrets. There, set yourself as **required reviewer** and allow only tags `v*`: then nobody gets at the key by
pushing a tag, without you saying yes. Secrets of the whole repository (Secrets and variables, Actions) work too, but are open to whoever can push. After moving them, delete them there.

| Secret | What |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | The `.jks` file as text, see below |
| `RELEASE_STORE_PASSWORD` | The password given to `keytool` |
| `RELEASE_KEY_ALIAS` | The alias. Without this secret: `notifguard` |
| `RELEASE_KEY_PASSWORD` | Only if the key has a password of its own. Without this secret: the store's |

In PowerShell, in the folder with the file, this puts the text on the clipboard:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\notifguard-release.jks")) | Set-Clipboard
```

## Each time

1. In `app/build.gradle.kts` raise `versionName` and `versionCode`. The code always goes up, by one will do.
2. In `CHANGELOG.md` add `## 1.5.2 (date)` and what changed, in words for whoever uses the app.
3. Merge to `main` and see that the tests pass there.
4. Tag `main` and push the tag:
   ```
   git checkout main
   git pull
   git tag v1.5.2
   git push origin v1.5.2
   ```

It stops before anything is published if the tag and the version differ, the code wasn't raised, the changelog has nothing on it, the tag isn't on `main`, a test fails or the
key is missing. To try again after a fix, delete the tag (`git tag -d v1.5.2`, `git push origin :v1.5.2`) and tag anew. Don't do that once the release is out: make the next version.

## Patch notes

They are made of the version's part of `CHANGELOG.md`, the issues closed since the last release and the pull requests merged since. Labels decide the heading:

| Label | Heading |
|---|---|
| `security` | Security |
| `enhancement`, `feature` | Features |
| `bug` | Fixes |
| anything else | Other |
| `skip-notes` | left out |

Write `Fixes #12` in a pull request and GitHub closes issue 12 when it is merged. Issues closed as "not planned" are left out. The first release has the changelog alone.

## Building a signed APK by hand

Set `RELEASE_STORE_FILE` (the path of the `.jks`), `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`, then `./gradlew :app:assembleRelease`.
Without them the APK is signed with the machine's debug key.
