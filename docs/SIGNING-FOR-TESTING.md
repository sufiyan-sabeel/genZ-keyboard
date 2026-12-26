# Test builds that update in place — one-time signing setup

## Why your installs fail today

Android refuses to install an APK over an existing app when the two are signed with **different keys**
(`INSTALL_FAILED_UPDATE_INCOMPATIBLE`). Until now every CI run generated a **new throwaway debug
keystore**, so every beta had a different signature — and installing a new one required uninstalling
the old one first.

**And uninstalling deletes your data.** I should have said that before telling you to uninstall beta 1.
Sorry — here is what it costs and how to avoid it from now on.

## What an uninstall destroys

| Data | In the app's backup? | Survives uninstall? |
| --- | --- | --- |
| Settings (theme, keyboard, AI keys) | yes | no |
| Learned words and bigrams | yes | no |
| Custom themes and theme images | yes | no |
| **VoiceFlow settings** (engine, model choice, tone, language) | **no** — separate preferences file | **no** |
| **Downloaded speech models** (30–190 MB each) | **no** — they live in app storage | **no**, must re-download |
| VoiceFlow history (last 20 transcripts) | **no** | **no** |
| Community session / creator profile | no | no (sign in again) |

## Step 1 — back up before you change anything

1. Settings → **Backup** → **Export** → save the file somewhere outside the app (Downloads, Drive).
2. Write down your VoiceFlow choices (engine, model, tone, translation) — they are not in the backup.
3. Note which models you had downloaded, so you know what to fetch again.

Restore after reinstalling: Settings → Backup → **Import**.

## Step 2 — create your own test keystore (once, on your computer)

Do this **on your own machine**. The keystore and its passwords must never be committed, pasted into
a chat, or written into a file in the repository.

```bash
keytool -genkeypair -v \
  -keystore genz-test.jks -storetype PKCS12 \
  -alias genztest -keyalg RSA -keysize 2048 -validity 10950 \
  -dname "CN=GenZ Test, O=GenZ Keyboard, C=IN"
```

`keytool` asks for two passwords. Use long random ones and keep them in a password manager.

## Step 3 — add them as repository secrets

Repository → **Settings → Secrets and variables → Actions → New repository secret**. Four secrets:

| Name | Value |
| --- | --- |
| `GENZ_TEST_KEYSTORE_B64` | `base64 -w0 genz-test.jks` (macOS: `base64 -i genz-test.jks`) |
| `GENZ_TEST_STORE_PASSWORD` | the store password |
| `GENZ_TEST_KEY_ALIAS` | `genztest` |
| `GENZ_TEST_KEY_PASSWORD` | the key password |

I could not add these for you: the GitHub App in use returns **403** on the secrets API. They have to
come from you — which is the right way round anyway, since I should never hold your signing key.

## Step 4 — what changes in CI

`.github/workflows/android.yml` now has a step *Prepare the persistent test signing key*. When the
secrets exist it:

- decodes the keystore into `$RUNNER_TEMP` (outside the workspace, gone when the job ends),
- exports the path and passwords as environment variables for Gradle,
- **never prints them**; the log shows only the certificate fingerprint after signing.

`app/build.gradle.kts` picks it up as `persistentTest` and applies it to the debug build type. With no
secrets set, behaviour is unchanged: the ordinary throwaway debug key.

## Step 5 — the last uninstall

Your installed beta was signed with a throwaway key, so it cannot be updated by a build signed with
your new persistent key. So: **back up (step 1), uninstall once, install the new APK**. From then on
every CI build carries the same signature and installs straight over the previous one — no uninstall,
no data loss.

## Verify a build before installing

```bash
apksigner verify --print-certs GenZ-Keyboard-*.apk | grep "SHA-256 digest"
```

Every future APK must show the same fingerprint. If it differs, do not install it — something signed
it with the wrong key.

## Rules that keep this safe

- `genz-test.jks` is never committed; `.gitignore` already covers `*.jks` and `*.keystore` — check it.
- Passwords live only in GitHub secrets and your password manager.
- This key is for **testing only**. Your production signing identity is untouched and separate; the
  release build type still refuses to sign without the real release keystore.
