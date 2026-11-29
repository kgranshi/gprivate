# Firebase Firestore Rules Deployment

The Web and Android clients use the same Firebase project and named Firestore database:

- Firebase project: `gen-lang-client-0727361599`
- Firestore database: `ai-studio-android-c6e7978b-290c-440c-88d3-2d26430be616`

## Required one-time GitHub secret

The GitHub Actions run on 2026-11-29 built the APK and deployed the Web bundle, but its Firestore-rules job explicitly skipped deployment because the repository secret `FIREBASE_SERVICE_ACCOUNT` was empty. A successful APK build or Cloudflare deployment does not publish Firestore rules.

To enable the rules deployment:

1. In Firebase Console, open project `gen-lang-client-0727361599`.
2. Open **Project settings → Service accounts** (or Google Cloud **IAM & Admin → Service Accounts**) and create a dedicated service account for CI.
3. Grant it the **Firebase Rules Admin** role. If the Firebase CLI reports a missing project-read permission, also grant **Firebase Viewer**.
4. Create a JSON key for that service account and download it. Keep this key private.
5. In GitHub, open repository `kgranshi/gprivate` → **Settings → Secrets and variables → Actions → New repository secret**.
6. Set the secret name to exactly `FIREBASE_SERVICE_ACCOUNT` and paste the complete JSON key file contents as its value.
7. Rerun the **Android Auto-Build & Firebase Auto-Deploy** workflow.

Do not put the JSON key in the repository, a source file, an issue, or a chat message. Do not replace `GOOGLE_SERVICES_JSON` or `FIREBASE_WEB_CONFIG`: those are client configuration values and cannot deploy Firestore security rules.

The workflow checks that the service-account project ID matches the Web and Android Firebase project IDs before deploying the rules configured in `firebase.json`. Firestore rules emulator tests are also run in CI.
