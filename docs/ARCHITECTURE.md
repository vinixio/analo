# ANALO — Architecture and Technology Stack

| Field | Value |
| --- | --- |
| Version | 0.1 |
| Date | 2026-12-18 |
| Status | Proposed architecture; validate through Android TV spike |
| Scope | Android-first, local-first, native playback, future cross-platform clients |

## 1. Architectural decisions

| ADR | Decision | Rationale / trade-off |
| --- | --- | --- |
| 001 | Native Android with Kotlin | Reliable TV focus and playback; reuse Android domain/data code across phone, tablet and TV. |
| 002 | Native UI and playback per platform | Better remote, accessibility and codec integration; Apple/Roku require additional implementation. |
| 003 | Modular local-first monolith | No mandatory server or account (an optional account exists); manageable initial development and offline catalog/preferences. |
| 004 | Platform-neutral data contracts | Enables later sync and clients without requiring Kotlin to run on Roku. |
| 005 | Separate provider catalog from user overlays | Preserve customization and progress when imported catalogs change. |
| 006 | Central authorization + local persistence | Policy enforcement at queries and playback; explicit profile isolation and crash resilience. |
| 007 | **Accepted.** Roku is the second official platform, before Apple | Owner decision. Roku is implemented natively in BrightScript/SceneGraph from the shared specification; it never claims a feature Android has not shipped. See [ROKU.md](ROKU.md). |
| 008 | **Accepted.** The repository stays a monorepo | Existing Android modules, packages, CI, signing and branches are not moved. Multiplatform structure (`apps/roku`, `shared/`) is added only when it has real content. See [MULTIPLATFORM.md](MULTIPLATFORM.md). |
| 009 | **Accepted.** Roku joins the optional Firebase sync | Same record envelope and merge rules as Android, local-first, no mandatory account, implemented in Roku Phase 8. Backend and sync design are not changed. Provider credentials are never synced by default. |
| 010 | **Proposed.** Shared contracts are reverse-documented from the Android implementation | Contracts describe what Android does; a change to one is an ADR. Alternatives: design contracts first (forces Android changes), or Kotlin Multiplatform (does not help Roku). Consequence: fixtures read by both platforms. |
| 011 | **Proposed.** Roku technology: BrightScript with SceneGraph (SGDEX only if it adds value), native Video node, BrighterScript tooling and Rooibos tests | The stable, publicly publishable SDK. Experimental SDKs are not production dependencies. Alternatives: a cross-platform framework (rejected by ADR 002), web wrapper (rejected). Consequence: domain rules are written twice and kept honest by fixtures. |
| 012 | **Accepted.** Roku IPTV-source entry: on-device keyboard first so Roku works alone, delivery through account sync after milestone D, companion pairing only if the owner approves a relay | Typing Xtream credentials with a Roku remote is painful. Pairing needs a relay whose privacy and cost need approval. Options, trade-offs and the honest security boundary are in [ROKU.md](ROKU.md) section 8. Owner approved this order (2026-12-22); the pairing relay still needs its own approval. |
| 013 | **Accepted.** Roku BACK at the app root: option A | Roku certification (criterion 4.6) requires BACK on the app home screen to exit, with at most one confirmation dialog. On Roku, BACK in analog live shows a single "Exit ANALO?" dialog and the quick menu opens with the options key (`*`), with a visible hint. Android keeps BACK = quick menu. Alternatives considered: quick menu with an Exit item (certification risk), quick menu on `*` with no dialog. See [ROKU.md](ROKU.md) section 5. |

Rejected for MVP: a web-wrapper player, a mandatory backend, premature microservices, and assuming one Flutter/React Native codebase supports every TV platform.

## 2. Technology stack

| Area | Proposed technology |
| --- | --- |
| Android language/build | Kotlin, Gradle Kotlin DSL, Android Gradle Plugin, version catalog |
| UI | Jetpack Compose; Compose for TV; Android Material 3 for touch layouts |
| State/navigation | ViewModel, StateFlow, coroutines, lifecycle-aware collection; navigation adapted to D-pad |
| Playback | AndroidX Media3 / ExoPlayer, MediaSession, platform decoders |
| Database | Room / SQLite, migrations, transactions, indexed pagination and FTS where useful |
| Settings | DataStore for device/global settings; Room for relational per-profile settings |
| Dependency injection | Hilt (validate against project needs) |
| HTTP | OkHttp; Kotlin serialization for JSON; streaming parsers for M3U/XMLTV |
| Artwork | Coil with bounded caching and authorization-aware keys |
| Background refresh | WorkManager for deferrable imports/checks; foreground actions only where allowed |
| Secret protection | Android Keystore-backed encryption (AES-GCM), private app storage; never log source credentials |
| Testing | JUnit, coroutine tests, fake provider and player, MockWebServer, Compose UI tests, instrumentation, Gradle CI |
| Versioning / CI | GitHub Actions, lint, formatting, unit tests, debug build; protected release signing secrets |
| Apple (future) | Swift / SwiftUI, AVFoundation / AVPlayer / AVKit, native persistence |
| Roku (future) | BrightScript, SceneGraph and Roku Video component; native persistence and transport |
| Sync (optional, implemented for profiles, favorites, preferences, progress) | Firebase Authentication and Firestore over REST; see ACCOUNTS_AND_SYNC.md |

Pin compatible stable toolchain/dependency versions during implementation. Do not freeze untested version numbers in this design. Proposed Android minimum API 26 for simpler initial support, subject to target-device inventory and current store target SDK requirements; lower only if testing justifies it.

## 3. Logical architecture

```mermaid
flowchart TD
    TV[Android TV UI] --> APP[Application state and use cases]
    Touch[Android touch UI] --> APP
    APP --> Policy[Authorization and profile policy]
    APP --> Catalog[Catalog and user organization]
    APP --> Playback[Playback coordinator]
    APP --> Prefs[Preferences and progress]
    Catalog --> Adapters[Provider adapters]
    Adapters --> Sources[Authorized M3U / Xtream / XMLTV]
    Catalog --> DB[(Room database)]
    Prefs --> DB
    Policy --> DB
    Playback --> Policy
    Playback --> Prefs
    Playback --> Engine[Media3 / ExoPlayer]
    Engine --> Streams[Authorized media streams]
    Prefs -.-> Sync[Optional Firebase sync]
```

Layer boundaries: presentation depends on application use cases; domain defines models and repository/player interfaces; infrastructure implements interfaces. Domain stays free of UI, Room, network DTOs and platform media classes where feasible. UI observes immutable state; commands go through use cases and authorization.

### Proposed initial repository layout (partly implemented)

This sketch predates the code. What exists today is `apps/android`, `core/domain`, `core/providers`, `core/designsystem`, `backend/firebase` and `docs`; persistence is hand-wired in `apps/android` (SharedPreferences and SQLite) rather than Room, and there is no Hilt. The multiplatform layout (`apps/roku`, `shared/`) is proposed in [MULTIPLATFORM.md](MULTIPLATFORM.md) and supersedes the `contracts/` folder below.


```text
analo/
  README.md
  docs/
    PRD.md
    ARCHITECTURE.md
  apps/
    android/              # single app/distribution initially; TV and touch entry points
  core/
    domain/               # entities, use cases, policy and interfaces
    data/                 # Room, migrations, repository implementations
    providers/            # M3U, Xtream-compatible API, XMLTV adapters
    playback/             # engine adapter, session and checkpoint writer
    security/             # secure credentials, PIN and authorization
    designsystem/         # tokens and shared UI patterns
  features/
    profiles/
    livetv/
    vod/
    epg/
    organization/
    settings/
  contracts/             # versioned schema and fixture contracts (future)
```

Start with the minimum Gradle modules needed to enforce boundaries; split further when implementation complexity warrants it. Separate TV/mobile UI components even if they ship in one Android build. No empty module scaffolding merely to mirror the diagram.

## 4. Data model

| Entity | Principal fields / constraints |
| --- | --- |
| Profile | UUID, name, role, policy ID, protected flag |
| Device | UUID, safe default profile, startup action, device override capabilities |
| Source | UUID, type, sanitized endpoint metadata, credential reference, enabled and last successful refresh |
| Content | Stable local UUID, source UUID, provider ID/type, title, classification/provenance, metadata, availability |
| StreamVariant | Content UUID, format, source-specific locator/secret reference, codecs if known |
| Series / Episode | Series UUID, season/episode numbers, provider IDs; episode is a stable Content identity |
| Category | UUID, owning profile, name, sort order, hidden flag |
| CategoryMember | Category UUID + content UUID, order, unique pair |
| ChannelOverride | Profile UUID + content UUID; display name/logo, number, hidden flag |
| Favorite | Profile UUID + content UUID; rank and added timestamp |
| PlaybackState | Profile UUID + content UUID, positionMs, durationMs, completion, last activity, revision |
| ContentPreference | Profile + content IDs; explicitly saved audio/subtitle override |
| ProfilePreference | Mode, audio/subtitle language and policy, UI, overlay and autoplay defaults |
| DeviceProfilePreference | Device UUID + profile UUID, supported presentation and startup overrides |
| ParentalPolicy | Allowed IDs, denied IDs, maximum age, unclassified/new-content policy, revision |
| EpgEvent | Mapped channel ID, UTC start/end, title/metadata; local time rendered via device timezone |

Use foreign keys and scoped composite unique keys. Store playback time in integer milliseconds and timestamps in UTC. Define stable ID mapping from source namespace + reliable provider ID + media kind. For M3U without stable IDs, assign local UUIDs, use normalized metadata fingerprints only when unambiguous, preserve tombstones and offer manual resolution. Never derive identity solely from a signed/rotating URL or title. Avoid storing full secret-bearing URLs in plaintext catalog tables.

Catalog updates run through staging and transactions. Upsert mapped entities, mark temporarily missing entries unavailable without deleting user overlays, and quarantine new content under restricted policy. Preserve EPG mappings and use bounded retention. Enforce explicit deletion/migration rules and test duplicate identities.

## 5. Providers and media compatibility

Define adapter capabilities: authenticate/validate, list categories/live/VOD/series, fetch details/variants and optional EPG. M3U does not guarantee adequate VOD/series metadata or classification; expose unclassified/unknown capabilities honestly. XMLTV is parsed incrementally and may be compressed; limit input size, entity expansion, timeouts and decompressed size. Disable XML external entities. Treat all playlist strings, URLs and metadata as untrusted.

Prefer HTTPS and protocols supported by platform players. HLS is the first cross-platform target. Android spike should test raw MPEG-TS, HLS with TS/fMP4, supported MP4/VOD, H.264/H.265 and multiple audio/subtitle tracks against actual hardware. Device, stream, codec, seeking and DRM determine compatibility. No promise of universal decoding; no DRM bypass. Provide localized error mapping and diagnostics without URLs or tokens.

Retries use bounded exponential backoff with cancellation, jitter, offline detection and latest-request-wins behavior. Honor source connection limits; do not prebuffer multiple live channels by default. Avoid any network operation on the main thread. Use a manual test fixture and known authorized streams, never public credential collections.

**Android catalog copy.** The last successful import (the raw provider responses) is kept in app-private, no-backup storage, encrypted with a per-write AES key wrapped by the Keystore, and bound to a hash of the source. At start-up it is parsed and shown first; the network import then runs in the background and replaces it only when something differs. A failed refresh keeps the copy; removing or changing the source replaces or deletes it. Authorization filters apply to it as to any import.

## 6. Playback and durable progress

PlaybackCoordinator owns one active session and engine instance. On channel/profile/content switch, cancel old work, flush valid old checkpoints, close old session, clear state, check policy, resolve authorized locator, apply effective preferences and open media. Late callbacks carry session IDs and cannot write into another session.

### Preference precedence

1. Explicit temporary session adjustment.
2. Explicitly saved content override for active profile.
3. Profile preferences with device override only for settings intended to vary by device.
4. Device-supported/default track selection.

Respect policy and capability restrictions above all layers. Store audio/subtitle language and role (not ephemeral track index); resolve against actual track metadata each time. A disabled subtitle preference selects no optional subtitle track; burned-in text cannot be disabled. Temporary settings are not persisted as permanent unless selected by user.

### Checkpoint flow

```mermaid
sequenceDiagram
    participant P as Player events
    participant W as Checkpoint writer
    participant D as Local Room DB
    participant R as Resume use case
    P->>W: Valid position every 5 seconds
    W->>D: Transactional upsert keyed by profile and content
    P->>W: Pause, seek, exit or lifecycle event
    W->>D: Flush latest valid position
    R->>D: Retrieve last committed position
    R-->>P: Seek when authorized, ready and seekable
```

Keep current position, duration/unknown duration, completion and timestamp; optionally maximum watched position for completion analysis. Serialize writes per key and carry a playback session/revision so stale callbacks or transient zeros do not overwrite a valid state. Seek explicitly after readiness, clamp to valid range and never interpret a missing duration as watched. Only an explicit Start Over action may reset progress. Distinguish restart from removal from Continue Watching. Preserve completed state until user clears it/replays; proposed thresholds match PRD.

No lifecycle callback is guaranteed on process kill/power loss, so periodic checkpoints matter. Target recovery within 10 seconds in controlled conditions; test process death, restart, seek, source refresh, duplicate playback callback and profile switching.

## 7. Profiles, authorization and security

Model presentation mode separately from role and authorization. Policy service evaluates role, explicit allow/deny, adult flag, trusted classification, new-content review status and authentication session. Deny overrides allow; restricted profiles default to deny. Ensure approved category membership does not auto-approve new catalog entries.

Apply policy before every content query, artwork fetch/cache display, EPG, search, recents, deep link, player preparation and resume. Query filtering should happen before pagination/ranking. A profile switch invalidates old UI/repository flows, clears artwork state and stops old media. Recheck active playback when policy changes. Treat unknown policy/database state as denied for restricted profiles.

Store PIN/password verifier using a vetted salted, deliberately expensive password KDF (Argon2id library or platform-vetted PBKDF2 with calibrated parameters), not plaintext or reversible PIN storage. Rate-limit failed attempts using durable state, reauthenticate protected operations, lock on timeout and use a secure recovery workflow to be designed. Low entropy PINs are a household control, not a replacement for device-level security. Use Android Keystore for encryption keys and random per-record nonces; no secrets in Git, logs or crash reports. Redact URLs, headers and query strings. Exclude secrets from Android backup by default.

Threat model includes profile crossover, unknown/incorrect provider metadata, stale callbacks, direct playback paths, catalog refresh, unauthorized restore, credential leakage and untrusted playlists. A rooted or compromised OS is outside app-only security guarantees. The app cannot prevent children leaving ANALO to use other apps; use separately configured OS controls as necessary.

## 8. Startup and platform constraints

Persist the selected safe startup policy and last authorized channel per device/profile. At app process start or resume, validate authorization and credentials, resolve the current channel, show progress or a safe empty state. Restore screens without assuming protected-profile authentication survived process termination. Optionally resume TV full screen.

Experiment with boot-completion signals and vendor-supported launch/launcher settings on physical Xiaomi hardware. Receiving a boot broadcast does not guarantee permission to launch an Activity; modern Android restricts background activity launches. Standby wake may only resume the existing activity, not emit a fresh boot signal. Launch automatically only if supported without bypassing platform security; no mandatory replacement launcher, overlay or accessibility workaround.

Provide a capability flag with supported/unsupported/unknown states and fallback to manual open + immediate restoration. Test cold boot, stand-by/wake, Ethernet/Wi-Fi delay, app backgrounding, forced stop and missing source. Do not automatically play restricted content or retain a privileged session across restart.

## 9. Optional sync

Implemented (see [ACCOUNTS_AND_SYNC.md](ACCOUNTS_AND_SYNC.md) section 10): an optional Firebase account (Authentication and Cloud Firestore over their REST APIs, no SDK, no Cloud Functions) syncs profiles, favorites, audio/subtitle preferences and playback position. Local state stays authoritative and the app is fully usable without an account or a connection. Each run is a three-way merge in `:core:domain` (`SyncPlanner`): current local value, a fingerprint of the last agreed value, and the cloud value; deletions are tombstones. Cloud data is untrusted: the codec validates and bounds it and `ProfileSyncRules` keeps the active profile, the last administrator and restricted profiles safe. Profiles, favorites and progress are stored as readable JSON (TLS in transit, owner-only Security Rules, readable by the service operator). Data of another account is never uploaded without an explicit merge.

Planned, not implemented: client-side encrypted IPTV source and admin PIN verifier (milestone D), an offline outbox with backoff, background/periodic sync, a "continue on another device" prompt, and device pairing by one-time code. Provider credentials are not synced yet; when they are, they require separately reviewed client-side encryption.

Original design notes kept for the planned parts: for playback use latest valid session activity, not maximum position; explicit restart/mark-unwatched must win over stale checkpoints; parental rules fail closed for children; no video proxying in MVP.

## 10. Cross-platform plan

| Platform | Reuse | Platform-specific work |
| --- | --- | --- |
| Android TV | Kotlin domain, Room, provider, policy and Media3 | Compose for TV, remote focus and actions, launch capability |
| Android touch | Same Android modules | Layout, gestures and touch editing |
| iOS/iPadOS | Contracts, domain rules, UI tokens and shared fixtures | SwiftUI, AVPlayer, persistence, auth, gestures, distribution |
| tvOS | Apple domain implementation | Focus engine, remote navigation, platform startup |
| Roku (second platform, owner decision) | Contracts, policy specification and fixtures; the Roku code re-implements the rules in BrightScript | BrightScript/SceneGraph, Roku Video node, Registry/file storage and remote constraints; see [ROKU.md](ROKU.md) |

Platform order (owner decision): Android first, Roku second, Apple later. Portable contract and conformance tests, rather than forced common UI, are the initial reuse mechanism. Kotlin Multiplatform may be evaluated for Android/Apple domain logic once the Android design stabilizes; it does not solve Roku. Use a native proof of concept before promising feature parity. Check Apple and Roku media support and store requirements before implementing or publishing.

## 11. Testing, CI and observability

- Unit: parsing, identity reconciliation, policy/default-deny, permission precedence, profile segregation, settings and progress.
- Integration: Room migration/transaction, interrupted imports, fake HTTP errors, checkpoint order, retry cancellation and offline restoration.
- UI: D-pad focus, empty categories, remote back, analog overlay, accessibility, touch/landscape.
- Physical: Xiaomi TV Box first, then tablet; codec/track matrix, repeated zapping, 10k channel/50k VOD import, cold/warm launch, power and network recovery.
- Security acceptance: new adult item cannot surface via any entry point; direct playback policy check; failed PIN attempts; no secret leakage in log/backup.
- GitHub Actions: run lint/format, unit tests and debug compilation on PRs; instrumented tests/emulator and physical-device checklist before releases. Signed release and Play/App Store distribution only when ownership, credentials and terms are settled.
- Metrics: startup to usable UI, time to first frame, p95 tune latency, checkpoint lag, import duration and playback error classes. Local diagnostics by default, opt-in sanitized export.

## 12. Implementation sequence and open risks

1. Create Android skeleton and physical playback spike (HLS + representative sources).
2. Source adapter, stable catalog IDs, Room and atomic refresh.
3. Profiles and central authorization; analog directional controls.
4. VOD checkpointing, subtitles/audio preferences and Continue Watching.
5. EPG, category editor, startup capability probe and reliability validation.
6. Touch UI and secure backup, then optional sync, Roku and then Apple.

Risks: unknown target Xiaomi generation, provider metadata/ID quality, heterogeneous codecs and seeking, OS-controlled startup, restricted-profile trust boundaries, high catalog volume and future sync conflicts. Validate each against PRD release gates. License and brand clearance remain open. Stack choices are proposals, not installed dependencies or completed features.

## References

- [Android Compose for TV](https://developer.android.com/training/tv/playback/compose)
- [Media3 supported formats](https://developer.android.com/media/media3/exoplayer/supported-formats)
- [Android background activity launches](https://developer.android.com/guide/components/activities/secure-bal)
- [Apple AVPlayer](https://developer.apple.com/documentation/avfoundation/avplayer)
- [Roku development overview](https://developer.roku.com/dev/docs/roku-overview)
- [Roku streaming specifications](https://developer.roku.com/dev/docs/media)

See [PRD](PRD.md).

## XMLTV program guide

- Source: an optional URL typed in Settings, or for Xtream sources the standard `xmltv.php` derived from the server, user and password. The custom URL is stored encrypted (like the source) in its own preference file and is **device-local: it is not synced with the account**.
- Download and parsing are streaming (`StreamFetcher`, `XmltvParser`): the file (tens of MB) is never held in memory. Plain and gzip bodies are accepted, size is capped, and nothing logs the URL.
- Only programmes of catalog channels that carry a guide id (`epg_channel_id` / `tvg-id`, `Channel.epgId`) inside a window of 2 h before to 48 h after now are kept, at most 150 per channel.
- The result replaces the previous copy atomically in a local SQLite database (`epg.db`, schedules only). A failed or empty download keeps the previous guide.
- Refresh: when a catalog arrives, at most every 6 hours, or on demand from Settings. Reading filters by the active profile (default-deny) like any other catalog data. Channels without XMLTV data still use the per-channel short guide (`get_short_epg`).

## Catalog organization

The household can hide, reorder and renumber live categories and channels, movie categories and movies, and series categories and series (Settings → Organize, administrator only, PIN when set). This is an overlay (`CatalogLayout` in `:core:domain`) stored separately from the catalog, so it survives every source refresh; items that are new in the source appear visible and at the end.

`AnalogViewModel.apply` applies the layout to the raw catalog first and only then runs `Authorization`. A globally hidden item therefore cannot be allowed to any profile, while per-profile parental lists keep working on what remains. The overlay is global for the household (never per profile). Channel numbers are unique: assigning a number already in use offers to swap with its owner. The number editor is remote-driven (digits, arrows, OK, BACK); by touch, tapping a row's number opens it as a text field with the numeric keyboard and Save, Reset and Cancel buttons.

The overlay never prunes itself: a partial or failed import must not erase the user's work. Not implemented yet: "move to position…" (reordering is one step at a time with UP/DOWN).
