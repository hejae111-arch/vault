# Mike Vault — Google AI Studio App & Game Store

Mike Vault is a native Android app & game distribution hub built in Kotlin + Jetpack Compose with a JARVIS-inspired dark cyan HUD aesthetic, powered by Firebase Authentication (Google Sign-In), Cloud Firestore, and Firebase AI Logic.

## Short Store Description

Curated JARVIS-styled vault for discovering, inspecting, installing, and publishing Android APKs and Google AI Studio web apps & games—with AI Store Scout, SHA-256 verification, version rollbacks, Developer Studio, and Admin review gates.

---

## Automated Release & Store Publishing Setup

This repository includes `.github/workflows/publish-apk.yml`, which automatically builds a signed release APK whenever you publish a **GitHub Release**, attaches the APK to the release, and submits it to your store's `/api/publish` endpoint as `pending` for admin approval.

### 1. Create Your Upload Keystore (Once)

Run this command on your local machine (never commit the `.jks` file or passwords to Git):

```bash
keytool -genkeypair -v \
  -keystore my-upload-key.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias upload
```

Then base64-encode the keystore file so GitHub Actions can store it safely:

- **macOS:** `base64 -i my-upload-key.jks | pbcopy`
- **Linux:** `base64 -w 0 my-upload-key.jks`
- **Windows (PowerShell):** `[Convert]::ToBase64String([IO.File]::ReadAllBytes("my-upload-key.jks")) | Set-Clipboard`

### 2. Add Repository Secrets in GitHub

Open your GitHub repository -> **Settings** -> **Secrets and variables** -> **Actions** -> **New repository secret**, and add:

| Secret Name | Value |
| --- | --- |
| `KEYSTORE_BASE64` | Base64 output of `my-upload-key.jks` from Step 1 |
| `STORE_PASSWORD` | Keystore password you chose in Step 1 |
| `KEY_PASSWORD` | Key password for the `upload` alias (usually same as `STORE_PASSWORD`) |
| `STORE_API_TOKEN` | Developer token generated inside Mike Vault -> **Studio** -> **Connect AI Studio** |
| `STORE_PUBLISH_URL` | Base HTTPS URL of your Mike Vault backend (e.g., `https://your-store.run.app`) |

### 3. Bump Version & Publish a Release

1. Update `versionCode` (integer, must increase each release) and `versionName` (e.g., `"1.1"`) in `app/build.gradle.kts`.
2. Add updated store screenshots to `/screenshots/`.
3. Commit and push to GitHub.
4. Go to **Releases** -> **Draft a new release** -> create a tag (e.g., `v1.1`) -> click **Publish release**.
5. GitHub Actions builds the signed APK, attaches it to the release, and submits it to `/api/publish` so it appears as `pending` in the Mike Vault Admin Panel for your approval.
