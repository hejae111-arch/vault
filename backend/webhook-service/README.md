# Mike Vault Backend Publish & Signed GitHub Webhook Service

Deployable on Google Cloud Run (`gcloud run deploy`) to handle:
- `POST /api/publish`: Authenticated via Bearer Developer Token (verified against SHA-256 `tokenHash` in Firestore `developer_tokens`).
- `POST /api/webhooks/github/:userId/:accountId`: Verifies `X-Hub-Signature-256` against backend env var `GITHUB_WEBHOOK_SECRET`, downloads release `.apk` assets, parses `packageName` + `versionCode` + permissions, computes SHA-256, rejects duplicate/lower versions, and stores a `pending` version in Firestore tagged with the sender's Connected Account.

## Environment Variables (Backend Only)
Never place secrets inside the Android APK or Firestore:
- `FIRESTORE_DATABASE_ID`: `ai-studio-android-mikevaul-74014997-ec1a-454e-8005-b03478f6582c`
- `GITHUB_WEBHOOK_SECRET`: Secret configured in GitHub Repository -> Settings -> Webhooks.
