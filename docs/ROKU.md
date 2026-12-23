# ANALO — Roku Plan

| Field | Value |
| --- | --- |
| Version | 0.1 |
| Date | 2026-12-22 |
| Status | Planning only. No Roku code exists. Every platform statement is labeled. |
| Decisions | ADR 007, 008, 009, 012, 013 Accepted; ADR 010, 011 Proposed ([ARCHITECTURE.md](ARCHITECTURE.md) section 1) |

**Labels.** **Verified** = read on the official Roku developer documentation on 2026-12-22 (the page is cited; wording can change, so re-check before relying on a number). **Assumption** = believed but not confirmed. **Proposal** = ANALO's suggestion for the owner. A claim without a label is a statement about the ANALO repository.

Roku adapts the existing specification. It does not change [DESIGN.md](DESIGN.md), [INTERACTION.md](INTERACTION.md), the authorization rules or the product wording. Roku never claims a feature that Android has not shipped ([MULTIPLATFORM.md](MULTIPLATFORM.md) section 5). Official sources: [Getting started](https://developer.roku.com/dev/docs/getting-started), [Developer setup](https://developer.roku.com/dev/docs/developer-setup), [Streaming specifications](https://developer.roku.com/dev/docs/media), [Publishing](https://developer.roku.com/dev/docs/publishing), [Certification](https://developer.roku.com/dev/docs/certification), [Legal](https://developer.roku.com/dev/docs/legal).

## 1. Technology stack

| Area | Finding | Label |
| --- | --- | --- |
| Language and UI | BrightScript with SceneGraph (XML components, nodes, fields, observers). The Video node plays media natively. | Verified (Getting started; Video node reference) |
| Networking | `roUrlTransfer` for HTTP(S); async results arrive as `roUrlEvent` on an `roMessagePort`. HTTPS needs a trusted CA file set with `SetCertificatesFile()` (the built-in bundle is `common:/certs/ca-bundle.crt`). | Verified ([roUrlTransfer](https://developer.roku.com/dev/docs/rourltransfer)) |
| Threading | Network and heavy work belong in Task nodes so the UI thread stays responsive. Community reports exist of odd failures when `roUrlTransfer` runs in Tasks; the official pages searched did not settle it. | Assumption; test in Phase 0 |
| Registry | Persistent, per app, **32 KB of zlib-compressed data**; survives exit and reboot; removed on uninstall or factory reset. `Flush()` is transactional. `GetSpaceAvailable()` reports free space. A section named "Transient" is cleared on reboot. | Verified ([roRegistry](https://developer.roku.com/dev/docs/roregistry), [ifRegistry](https://developer.roku.com/dev/docs/ifregistry)) |
| Other storage | Package `pkg:/` is read-only; `tmp:/` is volatile; `cachefs:` may be evicted (forum, anecdotal). Whether any other persistent writable area exists on all supported models is not confirmed; some models offer external storage. | Verified for the 32 KB registry ([File system](https://developer.roku.com/dev/docs/file-system)); rest Assumption |
| Package size | The forum answer says the package limit is 4 MB and is not increasing. | Assumption (forum) |
| Tooling | VS Code with the community BrightScript/BrighterScript tooling (RokuCommunity), the Rooibos unit-test framework (community project, used in production by many companies), the Roku static analysis tool, the Resource Monitor and on-device debug console. Static analysis must pass to publish. | Verified for static analysis ([Publishing](https://developer.roku.com/dev/docs/channel-publishing-guide)); community tools Assumption |
| Cloud Emulator | A "Roku Cloud Emulator User's Guide" exists on the official site. Availability, cost and limits for ANALO are not confirmed. | Verified that it exists ([RCE guide](https://developer.roku.com/dev/docs/rce)); availability Assumption |
| Physical testing | Required. Roku recommends testing on the low-end platform (for example Roku Express) for performance. | Verified ([Performance](https://developer.roku.com/dev/docs/performance-guide)) |

**Proposal (ADR 011):** BrightScript with BrighterScript tooling, SceneGraph with plain components (add SGDEX only if it measurably helps), the native Video node, Rooibos unit tests fed by the shared fixtures. Do not depend on any experimental SDK in production; the "RSG 2.0" SDK was described as not yet for production without Roku's help.

## 2. Application architecture

Mirror the Android boundaries conceptually: authorization, providers, playback and checkpointing, profiles, sync. Domain rules are re-implemented in BrightScript and kept honest by the shared fixtures.

```text
apps/roku/                         # created only when Phase 1 starts
  manifest
  source/main.brs                  # entry point: show the splash scene, start the scene graph
  components/
    scenes/                        # AppScene (root), focus ownership, BACK/HOME handling
    screens/                       # Splash, ProfilePicker, AnalogLive, QuickMenu, Guide, Movies,
                                   #   Series, Detail, Player, Settings, Parental, Pin
    tasks/                         # CatalogTask, XmltvTask, SyncTask, ProgressTask (all I/O off the UI thread)
    widgets/                       # shared tiles, buttons, focus ring, top bar
  domain/                          # authorization.brs, progress.brs, favorites.brs, layout.brs, syncPlanner.brs
  data/                            # registry store, source store, catalog cache, profile repo
  images/ fonts/                   # raster logo exports, wallpaper per resolution
  tests/                           # Rooibos specs that load ../../shared/fixtures
```

Concerns:

- **Entry and state:** one root scene owns focus and a single state object (current profile, destination, catalog snapshot). Screens observe fields; state is replaced, not mutated in place, as in the Android `AnalogUiState`.
- **Focus management:** SceneGraph moves focus between nodes; each screen sets its initial focus and restores the last one when BACK returns (INTERACTION section 5).
- **Provider integration, catalog, EPG:** Tasks fetch and parse; results are handed to the scene in small chunks. See section 3 for catalog volume.
- **Playback controller:** wraps the Video node, owns one session id, throttles checkpoints to 5 s, flushes on pause, seek, stop and content switch.
- **Persistence:** the 32 KB Registry holds profiles, policy, favorites, preferences, a bounded progress table and the sync session. Anything larger is re-fetchable cache or lives in the cloud when signed in (section 7).
- **Errors, logging, performance:** the same neutral error states as Android; logs never contain URLs with credentials. Performance budget follows Roku's guidance: tile-to-tile movement within about 250 ms and animations at 30 fps or better on the low-end device, and stay under 75% of the foreground memory limit that the Resource Monitor displays (Verified, [Performance](https://developer.roku.com/dev/docs/performance-guide), [Resource Monitor](https://developer.roku.com/dev/docs/resource-monitor)).

## 3. Source compatibility

What the Android app supports **today** (from the code):

| Source or feature | Android today | Roku |
| --- | --- | --- |
| Xtream Codes: live, VOD, series | Implemented | Planned, Phases 4 and 6 |
| M3U / M3U8 playlist (live; no VOD distinction) | Implemented | Planned, Phase 4 |
| XMLTV guide (provider and custom URL) | Implemented | Planned, Phase 7 |
| HLS playback | Implemented (Media3) | Phase 2 proof of concept |
| MPEG-TS, MP4 and other containers | Whatever the provider URL serves and Media3 decodes | See below |
| Encrypted source in sync, device pairing | Planned (milestone D) | Planned |

Roku playback limits:

- Verified ([Streaming specifications](https://developer.roku.com/dev/docs/media), [Video](https://developer.roku.com/dev/docs/video-requirements), [HLS and DASH](https://developer.roku.com/dev/docs/hls-and-dash)): HLS and DASH are the preferred protocols; video codecs are H.264, HEVC and AV1 (AV1 over DASH only); MP4/MOV/M4V carry AVC or HEVC with AAC, AC3 or EAC3 audio.
- Verified ([Closed caption](https://developer.roku.com/dev/docs/closed-caption)): sideloaded TTML, WebVTT and SRT are accepted for HLS and DASH; EIA-608 captions embedded in H.264/HEVC; WebVTT is **not** supported for progressive MP4 VOD.
- Not confirmed (Assumption): live **raw MPEG-TS over HTTP** (common in IPTV panels, played by Android), non-standard codecs (MPEG-2, VP9 variations), and the exact audio-track and subtitle-track selection fields of the Video node. Phase 2 must test real, authorized sources of each kind.

**Formats that work on Android but may not on Roku (Assumption until tested):** raw `.ts` live streams, MPEG-2 video, codecs outside the list above, embedded text subtitle formats other than those listed, and any stream that depends on a header or user agent the Roku player cannot set.

**No transcoding server and no streaming proxy.** ARCHITECTURE section 9 rules out video proxying in the MVP. Revisit only with evidence, cost and privacy analysis and an owner decision.

### Catalog volume (13,000+ channels)

Hiding categories in Organize reduces what is drawn, not what is downloaded and parsed. On Android that is negligible: the raw catalog lives in memory, a few MB. On Roku it matters more because of memory limits and slow BrightScript parsing (Verified that Roku enforces per-app memory limits and degrades before termination; the numeric limit depends on the model, check the Resource Monitor). **Proposal:** (1) fetch live streams per category (Android currently calls `get_live_streams` without a category; whether the target panels honor `category_id` is an Assumption to test); (2) parse incrementally in a Task and keep only compact records (id, number, name, EPG id) in memory; (3) apply the household layout while ingesting, so hidden categories are dropped before they are stored; (4) lazy-load logos. Roku does not offer the Organize editor in its first release (section 10); it applies a layout received from sync.

## 4. Visual identity (adapted, not redesigned)

[DESIGN.md](DESIGN.md) is the only authority. Same Midnight & Ivory tokens (`#0B111B` background, `#202E49` primary glow, `#0E1117` surface, `#202837` elevated surface, `#F5F1E7` ivory text and accent, `#B9C3CD` secondary text, and the rest of the semantic palette), exported from `:core:designsystem` (MULTIPLATFORM section 2).

- **Immersive Glass:** DESIGN already allows a solid tinted fallback when blur is unsupported or slow. **Proposal:** no blur on Roku; use the `surface` color at partial alpha over content and a solid `surfaceElevated` where contrast needs it. Evaluate on the low-end device before adding anything else. Roku's alpha blending support and cost are an Assumption to test in Phase 1.
- **Wallpaper:** pre-rendered images per supported UI resolution (Roku apps declare HD and FHD; **Assumption**, verify the current resolution list in the manifest documentation) produced from the same token values, not hand-painted. The wallpaper in use is whatever `DESIGN.md` specifies at the time Roku Phase 1 starts. `DESIGN.md`'s background policy currently predates PR #32 (see MULTIPLATFORM section 10); Roku consumes the aligned version. This plan neither adds nor documents any wallpaper artwork.
- **Preserved:** the visual hierarchy, the focus ring (ivory ring plus fill, never color alone), Continue Watching prominence, the welcome screen (logo, tagline, about 1.8 s, any key skips) and "no persistent chrome in analog mode".
- **Wording:** identical to Android. Brand `analo.`; tagline Spanish "Del ayer al hoy.", English "From yesterday to today." (owner-confirmed).
- **Logo and store assets (Proposal):** raster exports of the `analo_logo_mark` vector: channel poster images and splash in the sizes Roku requires (list to be taken from the current Publishing documentation at Phase 1; Assumption), a monochrome variant if required, and a mark on transparent background. The exact vector or SVG source from the owner is still open.
- **Wordmark font:** not bundled on Android yet and DESIGN lists exact licensed typefaces as open. Roku can ship fonts in the package (Assumption); licensing must permit embedding. Until decided, use the same system fallback as Android.

## 5. Remote control

[INTERACTION.md](INTERACTION.md) is the contract. Roku keys map onto its semantic actions and never change them.

Roku facts (Verified, [Remote control events / onKeyEvent](https://developer.roku.com/dev/docs/onkeyevent), [Certification](https://developer.roku.com/dev/docs/certification)): HOME is handled by the system and cannot be intercepted; BACK reaches `onKeyEvent` and should return false to let it bubble; the options key is the `*` button; dialogs intercept all keys except HOME and close with BACK or HOME; when the Video node has focus and the app handles no `*` event, a system overlay opens; replay (jump back about 10 to 25 seconds) arrives as an ordinary key event. Long-press detection is **not confirmed** (the handler receives press and release, which would allow timing, but this is unverified).

### BACK at the app root: decided, option A (ADR 013)

Roku certification criterion 4.6 (Verified): pressing BACK on the app's home screen must exit the app and return to the Roku home screen; one confirmation dialog immediately before exit is allowed. ANALO's analog mode uses **BACK to open the quick menu**.

Owner decision (2026-12-22): **option A**. The options considered were:

- **A. Exit with confirmation.** In analog live, BACK shows a single dialog "Exit ANALO?" with the quick menu reachable from `*`. Compliant; changes the Android semantics only on Roku.
- **B. Quick menu doubles as the exit opportunity.** BACK opens the quick menu with "Exit ANALO" as an item, and BACK pressed again on the menu exits. Keeps discoverability and Android parity; may be judged as not exiting directly. Risk.
- **C. Quick menu on `*`, BACK exits.** Fully compliant; relies on a key most users do not know, so the on-screen hint and the dial become the discoverable path.

**Decision:** A. On Roku, BACK in analog live shows one "Exit ANALO?" dialog; the quick menu opens with `*`, with a visible on-screen hint, and remains reachable through the dial. Android is unchanged. B and C are not planned.

### Keys

| Roku key | Semantic action | Note |
| --- | --- | --- |
| UP / DOWN / LEFT / RIGHT | Same as INTERACTION per context | |
| OK | Same as INTERACTION per context | |
| BACK | Per context; at the root see above | Never bypasses a PIN dialog |
| HOME | System | Never intercepted |
| `*` (options) | Proposal: open the quick menu where BACK cannot | Never the only path to an essential action |
| Replay | Proposal: seek back 10 s in the VOD player | Same effect as the focused seek bar, which stays the primary path |
| Rewind / fast-forward | Proposal: seek 10 s steps in VOD | Not used on live TV (no destructive action) |
| Play / pause | Toggle in VOD; no destructive action on live | |
| Number keys | Not present on most Roku remotes (Assumption) | The on-screen dial already covers channel entry |
| Long OK | Omitted on Roku until long-press is verified | INTERACTION already says to omit unreliable shortcuts and keep the regular menu path |

### Per context

Contexts: analog live, complete live, guide, movies, series, detail, VOD player, quick menu, profile picker, PIN dialog, settings and channel organization. For each, Roku reuses the matrix in INTERACTION section 3 row for row; only the BACK-at-root rule (above), `*`, replay and long-press rows differ. Two behaviors are inherited verbatim: the startup profile picker blocks BACK, and PIN dialogs never bypass protection. Channel organization is not offered on Roku in its first release.

## 6. Profiles and parental controls

Use the existing model; no new one is designed here: roles Administrator, Standard, Child, Guest; Child and Guest are default-deny; allow/deny sets per profile; the global layout hides before authorization; authorization is checked at every entry point and again before playback; the startup picker and per-profile start screen apply (MULTIPLATFORM section 4).

Administrator PIN: Android stores a PBKDF2WithHmacSHA256 verifier (150,000 iterations) and rate-limits with a lockout that survives restarts.

Roku limits and an honest boundary:

- The Registry is app-private (Verified: per application) but is **not documented as encrypted or hardware-protected**; treat it as readable by anyone with physical access to a developer-mode device or by Roku. (Assumption on exact exposure.)
- BrightScript offers hashing and cipher objects; whether PBKDF2 is available and fast enough on a low-end device is **not verified**. **Proposal:** a salted HMAC-SHA256 iteration count tuned to what the low-end device can do in under about a second, the same lockout state machine (5 free attempts, 30 s doubling to 15 min) stored in the Registry. State plainly in the product: the PIN protects against household children, not against someone attacking the device.
- This is a weaker guarantee than Android's hardware-backed Keystore for the IPTV source. It must be written in the Roku settings text and in the channel description as a limit, not hidden.

## 7. Playback continuation

Platform-neutral contract (MULTIPLATFORM section 4, from `Progress.kt` and `CheckpointWriter.kt`): key is profile plus stable content id; fields `positionMs`, `maxPositionMs`, `durationMs`, `status`, `lastPlayedAt`, `hidden`. Checkpoint every 5 s; flush on pause, seek, exit, lifecycle stop and content switch; a transient zero or late callback never overwrites valid progress; only an explicit Start Over resets. Show in Continue Watching after 15 s; complete at 95% or natural end (implemented in Android; the PRD still calls them provisional). Sync conflict: latest valid session activity, not maximum position.

Roku specifics:

- **Position source:** the Video node `position` field (read-only, seconds) and `seek` to resume (Verified, [Bookmarking](https://developer.roku.com/docs/developer-program/media-playback/bookmarking.md)). Since Roku OS 9.3 a pause also records a position (Verified).
- **Termination:** HOME or power loss gives no guaranteed callback (Assumption). Therefore the 5 s checkpoint is the safety net and the flush on key events is best effort; at most about 5 s are lost.
- **Registry write cost:** writes are not durable until `Flush()`, and the whole Registry is 32 KB compressed. **Proposal:** keep a bounded progress table (most recent N records, evict the oldest completed first), batch writes at the checkpoint, write only on change. Record size is about 100 bytes, so the budget is a few hundred records at most, shared with everything else in the Registry. When signed in, the cloud holds the full history.
- **Roku requirements:** apps must bookmark VOD longer than 15 minutes and keep bookmarks at least 30 days (Verified, Bookmarking). ANALO's 15 s threshold and unbounded retention differ; the Registry limit means a bounded table, so this needs a certification check. Risk.
- **Conformance fixtures** both platforms pass: threshold boundaries (14.9 s, 15 s, 94.9%, 95%), unknown duration, transient zero over valid progress, resume clamping, hidden vs restarted, session-id mismatch, per-profile isolation.

## 8. IPTV source credentials and source entry

"Credentials" means the user's own Xtream Codes username and password or M3U URL, not Roku developer accounts. Rules under every option: not synced by default and never in readable form; never logged; no private endpoint committed.

| Option | Usability | Security and privacy | Cost |
| --- | --- | --- | --- |
| A. On-device entry with the on-screen keyboard | Poor: long URLs and passwords by remote; error-prone | Data never leaves the device; stored in the Registry (not encrypted at rest, see section 6) | Lowest; always needed as fallback |
| B. Companion pairing: the TV shows a short one-time code and a web page or the Android app; the user types the source on a phone and it is delivered to the TV | Good | Needs a relay that carries the source once; it must be end-to-end encrypted to the TV's key and deleted after delivery; adds backend work and a privacy review | Highest; needs hosting and a threat model |
| C. Receive the source through account sync | Good once Android has it | Encrypted source is **planned (milestone D), not implemented**; must stay client-side encrypted | Depends on milestone D and on Roku crypto (Assumption) |

**Decision (ADR 012, owner approved 2026-12-22):** build A first so Roku works alone; adopt C after milestone D if Roku can decrypt safely; build B only if the owner approves a relay (not approved yet).

How Roku would store it: the Registry, under its own section, in the smallest form (URL or host plus credentials), never in a log, never in the sync document. Honest boundary: anyone who can read the device's app data can read the source; ANALO cannot offer Keystore-level protection on Roku.

## 9. Distribution and certification

- **Verified** ([Publishing](https://developer.roku.com/dev/docs/channel-publishing-guide), [Packaging](https://developer.roku.com/dev/docs/packaging-channels)): a signing key is generated on the device with `genkey`, and the developer ID and password are needed for each re-package; beta apps are shareable without certification (up to 20 users, up to 120 days, not publishable to the store); static analysis must pass; a public channel goes through certification ([Certification](https://developer.roku.com/dev/docs/certification)).
- **Not confirmed:** current enrollment steps and fees, regional availability, whether non-certified private channels are still offered to new developers (the forum suggests they were retired), and Roku's review stance toward user-supplied IPTV.
- **Content rights (Verified, [Legal](https://developer.roku.com/dev/docs/legal)):** the publisher is responsible for the rights to what the app delivers, and Roku can remove content or apps for rights issues. ANALO supplies no content, which helps, but a player that opens arbitrary playlists may still be judged on how it is described and used. **Risk, no assumption of approval.** Other IPTV players in the store (see [COMPETITIVE_ANALYSIS.md](COMPETITIVE_ANALYSIS.md)) do not imply ANALO will be approved, and Xtream Codes support is not guaranteed to pass review.
- **Privacy policy and store text:** required; keep the "media client, no content supplied" wording and the honest security limits.
- **Certification readiness** is a phase, not an afterthought (Phase 10).

## 10. Roadmap and parity matrix

Each phase lists Android parity needed first, acceptance criteria, dependencies, risks and tests. Phase numbering follows the owner's list (0 to 10; the original prompt said "0 to 9" but listed eleven phases).

| Phase | Scope | Android parity required | Acceptance | Main risks | Tests |
| --- | --- | --- | --- | --- | --- |
| 0 | Architecture and platform validation | none | The open items of section 11 answered on a real device: raw TS, HTTPS to Firebase, Registry size, Task threading, key handling | A blocking limit | Spike apps, written results |
| 1 | Skeleton and welcome screen | Splash | Package installs in developer mode; welcome screen identical wording and timing; any key skips | Fonts, asset sizes | Manual on device, static analysis |
| 2 | Authorized HLS playback proof of concept | HLS | An authorized synthetic HLS stream plays and stops cleanly; BACK/HOME correct | Format gaps | Device matrix of formats |
| 3 | Analog navigation | Analog live | UP/DOWN/LEFT/RIGHT/OK per INTERACTION with synthetic channels; dial for number entry | BACK-root decision | Rooibos plus manual focus tests |
| 4 | Provider and live TV | Xtream, M3U, no-source screen | Source entry (option A), catalog import within memory budget, live tuning | Catalog volume, keyboard entry | Fixtures, synthetic servers |
| 5 | Profiles, favorites, parental controls | Profiles, PIN, default-deny, favorites | Authorization fixtures pass; PIN lockout; picker blocks BACK | PIN strength | Conformance fixtures |
| 6 | Movies, series, continuation | VOD, series, progress | Progress fixtures pass; resume clamping; bounded progress table | Registry budget | Conformance fixtures |
| 7 | Guide and customization | XMLTV, time grid, layout record | Guide for authorized channels; layout applied from sync or defaults; no Organize editor | Parse cost, memory | Fixtures, low-end device |
| 8 | Optional account and sync | Sync of profiles, favorites, preferences, progress, layout | Same envelope; planner and safety-rule fixtures pass; works signed out | TLS, API-key restriction, session storage | Sync conformance fixtures, fake server |
| 9 | Family beta | all above | Beta app with real households and authorized sources; defects triaged | Feedback volume | Beta checklist |
| 10 | Certification and release | all above | Certification criteria pass; store assets; privacy text | Review stance on IPTV | Certification test list |

Roku does not ship a feature before its Android counterpart has. Not on Roku in the first release: the Organize editor, launch on power-on and the custom EPG URL entry (a long URL by remote; it can come from sync later, Android keeps it device-local today).

## 11. Optional account and sync on Roku (ADR 009, Accepted)

Roku joins the optional Firebase sync, in Phase 8. It stays local-first: fully usable with no account and no connection; local storage is authoritative. Nothing in `backend/firebase/` or the Android sync design changes.

Must be re-implemented in BrightScript and proven by shared fixtures:

- The record envelope `{kind, id, updatedAt, deviceId, deleted, payload}`; kinds `profile`, `favorites`, `media`, `series`, `progress`, `layout`; document id `kind_<SHA-256 hex of id>` (Android: `SyncCodec`); id at most 512 characters, payload at most 400,000 bytes.
- The three-way planner (`SyncPlanner`): local value, stored fingerprint of the last agreed value, cloud value; only the side that changed wins; if both changed, the newer wins (progress uses its own `lastPlayedAt`).
- The safety rules (`ProfileSyncRules`): never delete or promote the active profile, at least one administrator, at most eight profiles, skip malformed or oversized records, restricted profiles still go through `Authorization`.
- The codecs, byte for byte where the payload is hashed or compared (deterministic encoding).

Gaps and risks (none blocks the plan; each is to be tested in Phase 0):

- **TLS:** Firebase Authentication and Firestore are plain HTTPS REST. `roUrlTransfer` needs a CA bundle (Verified); that the bundle covers Google's chain and that TLS settings are compatible is an **Assumption**. If not, options without changing the backend: supply a CA file in the package, or defer Roku sync.
- **Sign-in session:** keep the refresh token and the uid in the Registry (32 KB budget, not encrypted at rest). Signing out clears them.
- **API key:** the public Firebase key is not a secret, but it can be restricted by app or referrer; Roku requests carry no Android package or referrer, so the key may have to be restricted by API only. Raise this with the existing "restrict the key" action item before shipping Roku.
- **Size:** the layout and progress payloads can exceed the Registry. Roku keeps compact local copies and relies on the cloud for the rest.
- **Privacy limits, stated honestly:** records are readable JSON, not end-to-end encrypted; only the IPTV source and the PIN verifier are planned to be encrypted client-side (milestone D) and neither is synced yet. **Provider credentials are never synced by default.**

## 12. Open questions for the owner

1. Decided: BACK at the app root is option A (section 5).
2. Decided order: keyboard first, then sync after milestone D; the relay of option B still needs approval (section 8).
3. Roku sync feasibility gaps: TLS, session storage, API-key restriction (section 11).
4. The exact logo source (vector or SVG) and the wordmark font and its license.
5. Brand clearance and the repository license (already open in the repo).
6. Whether to ask Roku about its stance on user-supplied IPTV sources before investing in Phase 4.

## 13. Phase 0 results (first device run, 2026-12-23)

Run on one device with the `apps/roku-spike` diagnostic channel: a 65" RCA Roku TV (model RC65RK), firmware 16.0.4, 1080p, Wi-Fi. One device is a sample, not a guarantee: low-end players still need the same run. Status: **Verified** (measured on that device).

| Question | Result | Consequence |
| --- | --- | --- |
| Registry capacity | 32,739 bytes free at start. Barely compressible text failed after about 36 KB; highly compressible text did not fail at 256 KB (the cap of the test). Dots in section names work. `Flush` took about 4 ms (1 KB) and 10 ms (8 KB). | Compression is real, so id lists and progress records (repetitive) should fit far better than the raw worst case estimated in the store stream. Still measure with real ANALO data before relaxing the 500-favorites cap. |
| PIN hashing | `roHMAC` and `roEVPDigest` exist; `roEVPKDF` does not. PBKDF2-HMAC-SHA256 built on `roHMAC` matches known test vectors. 10,000 iterations took about 0.69 s; 150,000 (Android) would take about 10 s. | Roku uses about 10,000 iterations, stored in the verifier record so it can be raised. This is a weaker PIN than Android, as already stated in section 6. |
| TLS from a Task | HTTPS to `firestore.googleapis.com` with `common:/certs/ca-bundle.crt` worked inside a Task (HTTP 404 on the root path, in about 0.5 s). | Firebase REST sync (section 11) is feasible on this axis. Session storage and API-key limits remain open. |
| Live playback | A live channel played from the user's provider over HTTPS as raw MPEG-TS (`streamFormat=ts`), with automatic format detection, and as HLS (`.m3u8`): `buffering` then `playing`, no error code. | Raw TS is **not** a blocker. Picture, sound, audio and subtitle tracks, and long-run stability were not inspected. |
| Decoders | MPEG-2, H.264, HEVC, VP9 and AV1 video; AAC, AC-3, E-AC-3 and MP3 audio all reported decodable. | No transcoding is needed for the codecs seen so far. |
| Large list download | A 45 MB, 159,754-entry M3U (13,168 live, 30,330 movie, 116,256 series-episode entries) was requested; the diagnostic produced no result after about six minutes. **Inconclusive.** | Do not rely on whole-list M3U for panels of this size. |

### Consequences for the plan

- **Large panels need the Xtream API by category.** A "plus" M3U for one real panel has about 160,000 entries; the Roku parser cap is 100,000. The catalog stream already fetches per category; the M3U path must warn and offer a live-only limit instead of loading everything.
- Providers can limit the account to one simultaneous connection: never open a second stream or download while playing.
- Remaining Phase 0 checks (not yet done): key events including long press and the options key, audio and subtitle track fields, resume behavior with `playStart`, memory under load, and a low-end device.
