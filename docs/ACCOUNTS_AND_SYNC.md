# Accounts and cross-device sync (design proposal)

Status: **sign-in and sign-up (milestone B) and sync of profiles, favorites, preferences and progress (milestone C) are implemented; the encrypted IPTV source and PIN verifier (milestone D) are planned.** Section 10 records what the code actually does and where it deviates from this proposal. Owner decisions: managed backend = **Firebase** (Spark free plan; changed from Supabase on 2026-12-21 because it allows separate free dev and prod projects and does not share users with another app); the account syncs profiles, favorites,
audio/subtitle preferences, playback position, the IPTV source **and the admin PIN verifier** (end-to-end encrypted, section 6).

## 1. Deviation from the current architecture

ARCHITECTURE.md and AGENTS.md say ANALO is local-first and avoids mandatory cloud dependencies. This design keeps that:

- The account is **optional**. Without it the app behaves exactly as today, fully local.
- Local storage stays the source of truth on each device; sync is a background replica, and the app works offline.
- Signing out keeps local data unless the user chooses to wipe it.

Once the owner approves this document, ARCHITECTURE.md must be updated to describe the optional sync boundary.

## 2. Backend

Decided: **Firebase** (Authentication with email + password, and Cloud Firestore). Reasons: the free Spark plan allows a separate `analo-dev` and `analo-prod` project, accounts are not shared with any other app, and no server code is needed. Per-user access is enforced by Firestore Security Rules (`request.auth.uid == userId`) over documents under `users/{uid}/...`. The app talks to a `SyncRepository` port in `:core:domain`, so the provider stays replaceable (Supabase was the alternative). Cloud Functions are not used because they need the paid plan. Check current quotas on the Firebase pricing page before release.

What the owner must provide (never commit these):

- Two Firebase projects (`analo-dev`, later `analo-prod`) created with the owner Google account. `google-services.json` is not needed (the app uses the REST APIs, section 10) and must not be committed.
- Firebase client config is not secret; security comes from the Security Rules. Admin/service-account keys must never ship in the app or the repo.
- Decide auth methods (email + password, magic link, Google), password rules and email templates in Spanish and English.

## 3. What is stored where

| Data | Synced | Notes |
|------|--------|-------|
| Account email | server | Needed for sign-in only |
| Profiles (name, role) and their parental policy | yes | Restricted profiles stay default-deny; see section 6 |
| Favorites | yes | Content ids only |
| Audio / subtitle preferences | yes | Per profile |
| Playback position | yes | One row per profile and content id |
| IPTV source (server URL, username, password / M3U URL) | **encrypted client-side** | Server stores ciphertext only |
| Admin PIN | **verifier only, encrypted client-side** | Never the PIN itself; see section 6 |
| Catalog, EPG, artwork | no | Re-fetched from the provider on each device |

## 4. Encrypting the IPTV source

Provider credentials are the most sensitive data. The server must not be able to read them:

1. The user chooses a **sync passphrase**, separate from the account password (the auth service sees the account password).
2. A key is derived on the device (Argon2id, or PBKDF2-HMAC-SHA256 with a high iteration count if Argon2 is unavailable) with a random per-account salt.
3. The source is encrypted with AES-256-GCM (random 96-bit nonce per write); the server stores `{salt, kdf params, nonce, ciphertext}`.
4. The derived key is kept in the Android Keystore on the device. The passphrase is never stored or sent.
5. A forgotten passphrase cannot be recovered. The user re-enters the source on one device and sets a new passphrase.
6. Never log the passphrase, key, plaintext source or tokens.

## 5. Sync model

- Each record has `updated_at` and `device_id`. Conflict rule: last writer wins per record (per favorite, per profile, per progress row).
- Progress is written at most every 5 s while playing, plus an exit flush, using the existing checkpoint rules (no transient zero overwrite).
- On opening content that has a newer position from another device, show "Continue from 12:30 (on Living room TV)" with a choice.
- Deletions are tombstones so they propagate.
- Writes go through a local outbox and retry with backoff. Failure never blocks playback.
- Policies: when a device receives a stricter policy it applies it immediately; a looser one only after the local PIN check (section 6).

## 6. Security of parental controls with accounts

- Security Rules: every document lives under `users/{uid}` and only `request.auth.uid == uid` may read or write; no public access; unknown paths are denied.
- A Child or Guest profile on a new device starts with **no allowed content** until its policy has synced. Missing data means deny.
- **Owner decision: the admin PIN travels with the account.** Only a PBKDF2 verifier (salt + hash + parameters) is synced, never the PIN, and it is encrypted on the device with the sync key before upload, like the IPTV source. A 4-digit PIN has too little entropy to survive offline guessing of a plain hash, so the server must only ever hold ciphertext. The sync passphrase is therefore required to restore the PIN on a new device. Lockout counters stay per device. Changing the PIN on one device replaces the verifier everywhere (last writer wins) and requires the current PIN.
- Signing in on a device never makes that person an administrator by itself; the Administrator profile still needs the local PIN.
- Rate limit sign-in attempts and show non-revealing errors.

## 7. Privacy and compliance

- Privacy notice in the app (Spanish and English): what is stored, where, and for how long.
- Account deletion in the app removes server rows; export of the user's data on request.
- No analytics or third-party SDKs are added for this feature.
- **Account responsibility text (owner decision).** Before creating an account the app shows, in Spanish and English, that the account must be opened by an adult who is responsible for it, for the profiles under it (including Child profiles) and for the content sources added. Creating an account requires an explicit adult confirmation (no pre-ticked box). Child and Guest profiles are local sub-profiles of that adult account and never have their own login. This text is a product statement, not legal advice: the owner must have it reviewed against applicable rules (e.g. COPPA, GDPR) before release.

## 8. UI

- Settings > Account: create account, sign in, sign out, delete account, sync status, "Sync now".
- Forms must be fully D-pad operable on TV; sign-in by code from a phone (device-code flow) is a later option, because typing a password with a remote is poor.
- New strings in Spanish and English; error, offline and retry states designed.

## 9. Milestones

1. **A. Interface redesign** (separate proposal; waiting for reference screenshots of the target look).
2. **B. Auth (done)**: sign-up, sign-in, sign-out, token storage in Keystore, account screen.
3. **C. Sync of profiles, favorites, preferences and progress (done; see section 10 for how it differs from this proposal)**. Not implemented yet: the local outbox with backoff and the resume-from-another-device prompt.
4. **D. Encrypted IPTV source sync.**

Each milestone has unit tests for the sync rules (conflicts, tombstones, default-deny on missing policy, no secrets in logs),
emulator verification, and a report. Cloud behavior cannot be proven without the owner Firebase project; until then only the
local logic and a fake `SyncRepository` are testable.

## 10. Implemented behavior (milestones B and C)

Where this differs from the proposal above, this section is what the code does.

- **No Firebase SDK.** The app uses the public REST APIs of Firebase Authentication and Firestore over OkHttp, so no Google Play services are needed (Android TV boxes often lack them) and no `google-services.json` is required. The only build input is the public API key and project id (`analo.firebase.apiKey`, `analo.firebase.projectId` in the git-ignored `local.properties`, or environment variables). Restrict the key to the app package and signing certificate in Google Cloud.
- **Storage layout.** One flat collection `users/{uid}/records`; each record is a document `{kind, id, updatedAt, deviceId, deleted, payload}` whose id is `kind_<hash of id>`, so rules stay a single owner-only match. Kinds: `profile`, `favorites`, `media`, `series`, `progress`.
- **Not end-to-end encrypted yet.** Profile names, roles, parental allow/deny lists, favorite ids, language preferences and playback positions are stored as readable JSON, protected in transit by TLS and by the Security Rules, but readable by whoever operates the Firebase project. The app says so on the Account screen. Only the IPTV source and the PIN verifier are planned to be encrypted client-side (milestone D); neither is synced yet.
- **Merge model (no outbox).** Instead of tracking modification times in every store, each run compares the current local value, a stored fingerprint of the last agreed value, and the cloud value (a three-way merge, `SyncPlanner`). Only the side that changed wins; if both changed, the newer version wins (progress compares its own "last played" time, everything else compares the device clock when the change was noticed), ties go to the larger device id. On first contact with a record the cloud wins, so a fresh install never overwrites the account with defaults. Deletions are tombstones. Clock skew between devices can therefore mis-order a true conflict; this is a known limitation.
- **When it runs.** At app start when signed in, right after sign-in or sign-up, when the app leaves the foreground, and on "Sync now". There is no continuous background sync and no "continue from another device" prompt yet; progress from another device is picked up at the next run.
- **Safety rules when applying cloud data** (`ProfileSyncRules`, tested): the active profile is never deleted or promoted to a more privileged role, at least one administrator always remains, at most eight profiles exist, malformed or oversized records are skipped, and a Child or Guest profile still only sees explicitly allowed content (every read goes through `Authorization`). Signing in never grants administrator rights.
- **Account deletion** first deletes every cloud record, then the sign-in account; if the data cannot be deleted nothing is deleted. Local data is never touched by signing out or deleting the account.
- **Not verified:** the Firestore Security Rules have only been compiled and deployed, not exercised by a sync run against the real project; the end-to-end flow was verified on the emulator against a local fake server.

## 11. Open questions for the owner

1. ~~Backend~~ Firebase (decided), Firestore location **nam5** (United States; owner decision, users are mostly in the Americas), production mode with the rules in `backend/firebase/firestore.rules`. PIN verifier syncs, encrypted (decided). Adult-responsibility text (decided, wording above).
2. ~~Create `analo-dev`~~ Done (Authentication email + password, Firestore `(default)` in nam5, rules deployed). Still open: restrict the API key in Google Cloud Console, and create `analo-prod` before a release.
3. Legal owner of the service and the final privacy policy text (the adult-responsibility statement is in, a full policy is not).

### Profile start screen

The profile record carries a `start` field (`Live`, `Movies` or `Series`). A missing or unknown value is read as `Live`, so older clients and older records stay compatible. It follows the same safety rules as the rest of the profile (an active restricted profile is never changed by the cloud).

## 12. Catalog layout record

The organization overlay (hidden categories/items, category and item order, channel numbers) syncs as a single record: kind `layout`, id `household`. It is encoded deterministically by `SyncCodec.encodeLayout` and validated strictly on decode (numbers must be integers in 1..9999; at most 60,000 ids). Payloads above the 400,000-byte limit are skipped by the sync service and stay on the device. Conflicts follow the same three-way rules as other records: on first contact the cloud copy wins, and a tombstone resets the overlay to defaults. The record travels in the same plaintext-at-rest form as the other sync records (see section 7).
