# ANALO Firebase backend (optional account sync)

Status: **rules only, nothing connected yet.** See `docs/ACCOUNTS_AND_SYNC.md`.

## Create the dev project (owner, in the Firebase console)

1. Create project `analo-dev` (Spark plan). Analytics is not needed.
2. Authentication: enable **Email/Password**.
3. Firestore Database: create `(default)` in **production mode**, location **nam5 (United States)**. The location cannot be changed later.
4. Register the Android app with id `app.analo.dev` and download `google-services.json`. Do not commit it to the public repository without owner approval.
5. Deploy the rules: `firebase deploy --only firestore:rules --project analo-dev` (from this folder).

Repeat with `analo-prod` (and the release application id) when preparing a release.

## Rules

`firestore.rules` denies everything except `users/{uid}/**` for the signed-in user whose uid matches. There is no admin or service-account key in the app or in this repository.
