# ANALO Firebase backend (optional account sync)

Status: `analo-dev` exists with Authentication (email + password) and Firestore, and the rules below are deployed. See `docs/ACCOUNTS_AND_SYNC.md` (section 10 describes what the app does).

## Create a project (owner, in the Firebase console)

1. Create project `analo-dev` (Spark plan). Analytics is not needed.
2. Authentication: enable **Email/Password**.
3. Firestore Database: create `(default)` in **production mode**, location **nam5 (United States)**. The location cannot be changed later.
4. Deploy the rules: `firebase deploy --only firestore:rules --project analo-dev` (from this folder).

Repeat with `analo-prod` when preparing a release.

## Client configuration

The app uses the public REST APIs (no Firebase SDK, no `google-services.json`). Two build inputs, in the git-ignored `local.properties` (or as environment variables `ANALO_FIREBASE_API_KEY`, `ANALO_FIREBASE_PROJECT_ID`):

- `analo.firebase.apiKey=<web API key of the project>`
- `analo.firebase.projectId=analo-dev`

With either missing the account screen reports "not available" and the app stays fully local. Restrict the key in Google Cloud Console to the Android package and signing certificate and to the Identity Toolkit and Cloud Firestore APIs. Debug builds only can point at a local fake server with `analo.firebase.authBase` and `analo.firebase.firestoreBase` (release builds ignore them).

## Rules

`firestore.rules` denies everything except `users/{uid}/**` for the signed-in user whose uid matches. There is no admin or service-account key in the app or in this repository. The rules have been compiled and deployed but not yet exercised against the real project by a sync run.
