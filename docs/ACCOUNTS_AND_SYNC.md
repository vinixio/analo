# Accounts and cross-device sync (design proposal)

Status: **design approved in part, nothing implemented.** Owner decisions: managed backend = **Supabase**; the account syncs profiles, favorites,
audio/subtitle preferences, playback position, the IPTV source **and the admin PIN verifier** (end-to-end encrypted, section 6).

## 1. Deviation from the current architecture

ARCHITECTURE.md and AGENTS.md say ANALO is local-first and avoids mandatory cloud dependencies. This design keeps that:

- The account is **optional**. Without it the app behaves exactly as today, fully local.
- Local storage stays the source of truth on each device; sync is a background replica, and the app works offline.
- Signing out keeps local data unless the user chooses to wipe it.

Once the owner approves this document, ARCHITECTURE.md must be updated to describe the optional sync boundary.

## 2. Backend

Recommended: **Supabase** (Auth + Postgres + Row Level Security). Reasons: email/password and magic-link auth built in,
per-user access enforced in the database, and a Kotlin client. Firebase is the alternative; the app talks to a `SyncRepository`
port in `:core:domain`, so the provider stays replaceable.

What the owner must provide (never commit these):

- A Supabase project (region close to the users; EU if users are in the EU), its URL and the **anon** key.
- The anon key is public by design and is protected by RLS. The `service_role` key must never ship in the app or the repo.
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

- RLS: every table has `user_id = auth.uid()` for select, insert, update and delete; no public access.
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
2. **B. Auth**: sign-up, sign-in, sign-out, token storage in Keystore, account screen. No data sync yet.
3. **C. Sync of profiles, favorites, preferences and progress** with the outbox and conflict rule, plus resume-from-other-device.
4. **D. Encrypted IPTV source sync.**

Each milestone has unit tests for the sync rules (conflicts, tombstones, default-deny on missing policy, no secrets in logs),
emulator verification, and a report. Cloud behavior cannot be proven without the owner's Supabase project; until then only the
local logic and a fake `SyncRepository` are testable.

## 10. Open questions for the owner

1. ~~Backend~~ Supabase (decided). PIN verifier syncs, encrypted (decided). Adult-responsibility text (decided, wording above).
2. Provide the Supabase project URL, **anon** key (never `service_role`), region, and which auth methods to enable (email + password to start).
3. Legal owner of the service and the final privacy policy text (the adult-responsibility statement is in, a full policy is not).
