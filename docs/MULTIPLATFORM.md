# ANALO — Multiplatform Strategy

| Field | Value |
| --- | --- |
| Version | 0.1 |
| Date | 2026-12-22 |
| Status | Proposal for owner review. Sections marked **Implemented** describe the repository today; everything else is **Proposed**. |
| Scope | Repository organization, shared artifacts, contracts, feature parity and release independence for Android, Roku and later Apple platforms |

This document changes no design, remote-control behavior or usability. Every platform adapts the existing specification ([DESIGN.md](DESIGN.md), [INTERACTION.md](INTERACTION.md), [ARCHITECTURE.md](ARCHITECTURE.md) section 7); none redefines it.

## 1. Platform roadmap

| Platform | Priority | Technology | State |
| --- | --- | --- | --- |
| Android TV / Google TV (Xiaomi TV Box is the target test device) | Primary | Kotlin, Compose for TV, Media3 | In development; verified on an emulator, device validation is the owner's checklist ([DEVICE_TESTING.md](DEVICE_TESTING.md)) |
| Android phones and tablets | Primary | Shares the Android modules | **Planned.** Today the only UI is the TV UI; there is no touch layout yet |
| Roku | **Second platform (owner decision)** | BrightScript, SceneGraph, native Video node | Planned; see [ROKU.md](ROKU.md). No code yet |
| tvOS, iOS, iPadOS | Later | Swift, AVPlayer | Not started |
| Web | Not planned | — | — |

Rules that hold on every platform:

- Native UI, native playback and native input. **No cross-platform UI framework.**
- Share **specifications, contracts and fixtures**, never UI code.
- Kotlin does not run on Roku. Roku re-implements the domain rules in BrightScript and proves conformance through shared fixtures.
- Local-first. Every platform is fully usable with no account and no connection; the optional account is an add-on.

## 2. Repository organization

### Implemented

The repository is already a monorepo and stays one (ADR 008). Gradle modules today ([settings.gradle.kts](../settings.gradle.kts)): `:apps:android`, `:core:domain` (pure Kotlin/JVM), `:core:providers` (pure Kotlin/JVM) and `:core:designsystem`. Also present: `backend/firebase/` (Firestore rules and indexes) and `docs/`. The only workflow is `.github/workflows/android.yml`; it has no path filters.

`ARCHITECTURE.md` section 3 sketches a larger layout (`core/data`, `core/playback`, `features/*`, a top-level `contracts/`). That sketch is not what exists: persistence is hand-wired in `apps/android` (SharedPreferences, SQLite for progress and the guide), not Room, and there is no Hilt. The code is authoritative.

### Proposed (do not execute without owner approval)

```text
analo/
  apps/
    android/            # exists
    roku/               # created only when Roku Phase 1 starts; nothing is scaffolded earlier
  core/                 # exists: Android/Kotlin core. Not moved or renamed.
    domain/ providers/ designsystem/
  shared/               # new, created only when it has real content
    contracts/          # versioned schemas, reverse-documented from the Android code
    fixtures/           # synthetic JSON fixtures consumed by every platform's conformance tests
    design-tokens/      # exported from :core:designsystem
    assets/             # raster exports of the logo mark, store assets
    localization/       # key catalog exported from Android strings.xml (en, es)
  backend/firebase/     # exists, unchanged
  docs/
```

`shared/` replaces the `contracts/` folder sketched in `ARCHITECTURE.md`; there is one layout, not two. Existing Android module paths, package names, CI, signing and open branches are untouched.

### Android remains the owner of tokens, strings and the logo

Today the sources are `:core:designsystem` (colors, typography), `apps/android/src/main/res/values/strings.xml` and `values-es/strings.xml`, and the `analo_logo_mark` vector drawable. Nothing is hand-duplicated into `shared/`:

1. (Stage 1 done: `shared/contracts` and `shared/fixtures` exist with Android conformance tests.) A small export script (a Gradle task or a plain script, decided when it is built) writes `shared/design-tokens/tokens.json` and `shared/localization/{en,es}.json` from those sources.
2. CI regenerates the files and fails on a diff (**drift detection**). A hand edit to a generated file cannot merge.
3. The logo vector is exported to PNG at the sizes each store needs. The exact vector or SVG source from the owner is still an open item; until then the Android vector is the reference.

Moving ownership out of Android (for example to a neutral token source) would be a separate ADR with its own approval.

```mermaid
flowchart LR
    subgraph Android[Android owns the sources]
      DS[":core:designsystem tokens"]
      STR["strings.xml en/es"]
      LOGO["analo_logo_mark vector"]
    end
    DS -->|export| TOK[shared/design-tokens]
    STR -->|export| LOC[shared/localization]
    LOGO -->|raster export| AST[shared/assets]
    CODE[":core:domain behavior"] -->|reverse-documented| CON[shared/contracts]
    CODE -->|golden outputs| FIX[shared/fixtures]
    TOK --> RK[apps/roku]
    LOC --> RK
    AST --> RK
    CON --> RK
    FIX --> RK
    CON --> AN[Android conformance tests]
    FIX --> AN
    CI[CI drift check] -.-> TOK
    CI -.-> LOC
```

### Staged migration plan (proposed, not executed)

| Stage | Change | Owner-approval gate | Main risk |
| --- | --- | --- | --- |
| 0 | This documentation, ADRs and the feature-status matrix | PR review | None to code |
| 1 | Create `shared/contracts` and `shared/fixtures` with the contracts of section 4 and Android tests that read them | Approve the contract list and the ADR on contract derivation | A contract that differs from the code; the tests catch it |
| 2 | Export tokens and localization; add the CI drift check | Approve the CI job (new workflow or a job in `android.yml`) | Flaky export; mitigate by making it deterministic |
| 3 | Create `apps/roku/` at Roku Phase 1 with its own workflow and path filters | Approve Roku technology ADR | Required-status-check interaction with path filters (section 9) |
| 4 | Roku conformance job consuming `shared/` | None beyond stage 3 | Fixture growth; keep them small and synthetic |

## 3. Shared versus platform-specific

**Shared at specification level:** the Midnight & Ivory tokens, the localization key catalog, the semantic remote-control action map, the portable data contracts of section 4, synthetic fixtures and acceptance criteria.

**Platform-specific:** UI, native playback, input handling, lifecycle, local persistence, protection of the user's own IPTV source details, performance tuning and packaging.

## 4. Portable contracts (reverse-documented from the Android code)

These describe what Android does today. They are not a better design. A change to any of them is an ADR for the owner. The code references are where the behavior lives.

**Stable content identity** (`Catalog.kt`, `XtreamClient.kt`, `M3uParser.kt`)
- `ContentId` and `CategoryId` are opaque strings. Xtream live channels are `xt:live:<stream_id>`, categories `xt:<category_id>`; M3U items are `m3u:<fingerprint>` where the fingerprint is the provider `tvg-id` when present, otherwise name plus group. Identity must survive a source refresh and must never contain the secret part of a stream URL.
- Channel: id, optional number, name, optional EPG id (`epg_channel_id` / `tvg-id`), optional logo (http/https only).

**Profile** (`Profile.kt`)
- `id`, `name`, `role` in {Administrator, Standard, Guest, Child}, `avatar` (index), `startScreen` in {Live, Movies, Series}. Child and Guest are *restricted*. `startScreen` is presentation only and never grants access.

**ParentalPolicy and authorization** (`Profile.kt`)
- Per profile: `allowed` and `denied` sets of content ids. `canAccess` is: denied wins; restricted profiles need an explicit allow; everyone else is allowed. Filtering removes categories that become empty so names and counts do not leak. It is applied before every list, search, favorites, guide, artwork request and again before playback.
- Global catalog layout (below) is applied **before** authorization: an item hidden for the household cannot be allowed to any profile.

**Favorites** (`Favorites.kt`)
- Per profile, an ordered list of content ids, newest first, at most 500. A favorite never grants access; reads are filtered by authorization. A virtual "Favorites" live category exists only when non-empty.

**Audio and subtitle preferences** (`MediaPreferences.kt`)
- Per profile: `audioLanguage` and `subtitleLanguage` as language codes or null (null audio = device default, null subtitle = off). Never track indexes. Offered languages: default, `en`, `es`.

**PlaybackState** (`Progress.kt`, `CheckpointWriter.kt`)
- Key: profile id plus content id. Fields: `positionMs`, `maxPositionMs` (furthest point), `durationMs` (nullable; unknown is never "watched"), `status` in {InProgress, Completed}, `lastPlayedAt`, `hidden` (removed from Continue Watching only).
- Rules **implemented in code**: checkpoint every 5 s (`CHECKPOINT_INTERVAL_MS`); visible in Continue Watching after 15 s (`MIN_VISIBLE_MS`); complete at 95% or natural end (`COMPLETE_FRACTION`); content that is completed or under 15 s resumes from the start; the resume position is clamped to the duration. The PRD calls these thresholds provisional until tuned on devices.
- `CheckpointWriter` flushes on pause, seek, exit, lifecycle stop and content switch (`FlushReason`), accepts samples only from the active session, ignores a transient zero over a valid position and never treats an unknown duration as watched ([DEVELOPMENT.md](DEVELOPMENT.md) section 9). A flush on profile switch is not a separate reason today. The conformance fixtures must pin these behaviors.
- There is no `revision` field today. The sync merge uses `lastPlayedAt` for progress ("latest valid session activity", not the maximum position).

**Catalog layout (organization overlay)** (`CatalogLayout.kt`)
- Household-wide, not per profile: hidden categories and items, category order, item order and channel number overrides, per kind (live, movies, series). Numbers are integers 1..9999 and unique; assigning a taken number swaps with its owner. New items in a refreshed source appear visible at the end. The overlay never prunes itself.

**Administrator PIN** (`AdminSecurity.kt`)
- 4 to 8 digits, PBKDF2WithHmacSHA256, 150,000 iterations, random 16-byte salt, 256-bit hash stored with the iteration count; five free attempts, then an exponential lockout from 30 s up to 15 min that survives process death.

**Sync record envelope** (`Sync.kt`, [ACCOUNTS_AND_SYNC.md](ACCOUNTS_AND_SYNC.md))
- `{kind, id, updatedAt, deviceId, deleted, payload}`; a tombstone has `deleted = true` and an empty payload. Kinds: `profile`, `favorites`, `media`, `series`, `progress`, `layout` (single record, id `household`). Id at most 512 characters, payload at most 400,000 bytes (larger payloads stay local). Document id in Firestore is `kind_<hash of id>`.
- Merge rules: three-way (`SyncPlanner`) with safety rules (`ProfileSyncRules`): the active profile is never deleted or promoted, at least one administrator remains, at most eight profiles, malformed or oversized records are skipped.

**Source configuration** (`SourceConfig.kt`)
- Xtream Codes (server, username, password) or an M3U/M3U8 URL. Never synced, never logged. See [ROKU.md](ROKU.md) section 8 for how each platform protects it.

## 5. Feature-status matrix for Android (from code and merged PRs)

Built from `develop` at commit `c493dff` (PR #38), not from the docs. "Verified" means exercised on the Android TV emulator by the author or by CI unit tests; **nothing is validated on the Xiaomi TV Box by the assistant**.

| Area | Status on `develop` | Notes |
| --- | --- | --- |
| Analog live navigation, channel number entry, on-screen dial | Implemented | Long OK action configurable |
| Complete-mode top bar, quick menu (floating top bar) | Implemented | BACK in analog opens the quick menu |
| Welcome splash | Implemented | |
| Startup profile picker, per-profile start screen | Implemented | Picker blocks BACK |
| Profiles, roles, administrator PIN, lockout | Implemented | |
| Parental administration, review queue, default-deny | Implemented | Under Settings |
| Xtream Codes (live, VOD, series) and M3U sources | Implemented | Encrypted with Android Keystore AES-GCM |
| No-source screen | Implemented | Debug fixtures are opt-in |
| Movies, detail pages, compact player controls, Continue Watching | Implemented | |
| Series, seasons, episodes, series progress | Implemented | |
| Audio/subtitle preferences per profile | Implemented | en/es |
| Favorites per profile | Implemented | |
| Program guide: XMLTV import (provider and custom URL), time grid | Implemented | Custom EPG URL is device-local, not synced |
| Channel logos | Implemented | New; `Channel.logo` |
| Organize screen (hide, order, renumber) | Implemented | No "move to position" |
| Optional account and sync (Firebase REST) | Implemented | Rules deployed but not exercised against the real project; not end-to-end encrypted |
| Encrypted source and PIN verifier in sync (milestone D) | **Planned** | |
| Launch on power-on (F10) | **Not implemented** | No boot receiver; feasibility spike open |
| Touch UI for phones and tablets (F11) | **Planned** | |
| Backup and restore (F12) | **Planned** | |
| Catch-up or recording | Not planned | The guide does not imply it |

## 6. Feature-parity strategy

A platform may claim a feature only when Android has shipped it **and** the platform passes the conformance fixtures for it. The parity matrix for Roku is in [ROKU.md](ROKU.md) section 10. Differences in capability (codecs, long-press, storage, secure storage) are documented per platform and must be stated to the user honestly; a weaker guarantee than Android's is explicit, never implied.

## 7. Testing

- **Contracts:** each contract in section 4 gets a JSON schema and fixtures. Android tests read the fixtures from `shared/`; Roku tests read the same files. A fixture is synthetic: no real credentials, URLs, provider data or commercial artwork.
- **Golden behavior:** authorization filtering, progress rules, resume decisions, layout application and the sync planner are pure functions, so golden input/output pairs are practical.
- **UI:** each platform tests focus order and BACK behavior against [INTERACTION.md](INTERACTION.md) section 8. UI is not shared and is not compared pixel by pixel.
- **Devices:** physical testing on the target hardware of each platform before any "verified" claim.

## 8. Release independence

Each platform builds, signs and ships on its own cadence with its own workflow, secrets and store process. A fixture or contract change is versioned; a platform may stay on an older contract version until it upgrades, as long as the sync envelope stays compatible. Android's `main`/`develop` flow is unchanged; platform folders do not block each other.

## 9. CI/CD proposals (nothing is added by this task)

- Keep `android.yml` unchanged. It has no path filters, so documentation-only PRs already run it.
- A future `roku.yml` with path filters on `apps/roku/**` and `shared/**`: lint and static analysis, package build, tests. **Warning:** if branch protection requires a status check that a path filter skips, the PR waits forever. Branch protection has not been confirmed in this repository, so do not assume it; decide filters and required checks together.
- A `contracts.yml` job validating schemas and fixtures, and the drift check of section 2. Both platforms' conformance tests consume the same files.
- No paid services, no credentials, no signing keys and no private IPTV URLs in the repository.

## 10. Risks

- Contracts drift from the Android code. Mitigation: Android tests read the shared fixtures.
- Roku limits (storage, memory, TLS, keys) cannot reproduce every Android behavior; see [ROKU.md](ROKU.md).
- Documentation already differs from code in places (see the conflict log in the pull request). Treat code as authoritative and fix the docs in small follow-ups.
- `DESIGN.md` background policy still describes the earlier wallpaper, while PR #32 changed the app background artwork. Aligning `DESIGN.md` with the merged code is a separate small documentation change; Roku consumes whatever `DESIGN.md` specifies after that.

## 11. Decisions

The decisions behind this document are ADRs 007–013 in [ARCHITECTURE.md](ARCHITECTURE.md) section 1: Roku second (Accepted), monorepo stays (Accepted), Roku joins optional sync (Accepted), shared contracts derived from Android (Proposed), Roku technology stack (Proposed), Roku IPTV-source entry order (Accepted), Roku BACK at the root, option A (Accepted).
