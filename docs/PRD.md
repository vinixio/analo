# ANALO — Product Requirements Document (PRD)

| Field | Value |
| --- | --- |
| Version | 0.1 |
| Date | 2026-12-18 |
| Status | Initial proposal for review |
| Product | ANALO |
| Initial audience | Households; personal use with the option to share the app |
| Initial platform | Android TV / Google TV (Xiaomi TV Box) |
| Proposed app language | Spanish initially, with internationalization from day one |

## 1. Vision and problem

**Today's technology. Yesterday's simplicity.** ANALO is an IPTV client for user-provided, authorized sources. Traditional players can overwhelm users with large catalogs, lose resume positions, or share audio and subtitle settings across everyone using a TV. ANALO makes the experience personal, simple, reliable and family-friendly.

### Goals

- Watch television using a basic remote, without persistent menus.
- Separate profiles, presentation preferences and privileges.
- Reliably resume playback and minimize lost progress.
- Make large catalogs manageable with user-defined categories.
- Protect children through catalog and playback authorization.
- Work locally without requiring an ANALO account, while supporting future expansion.

### Non-goals for the MVP

No content, IPTV subscriptions or playlist hosting; no proprietary ads; no bypassing provider restrictions, DRM or platform controls. Universal codec compatibility and launch-on-power are not guaranteed. No mandatory cloud backend or Apple/Roku clients in the first release.

## 2. Personas and experiences

| Persona | Need | Experience |
| --- | --- | --- |
| Household administrator | Set up sources, organization and security | Complete |
| Traditional-TV viewer | Few channels, minimal menus and simple navigation | Analog |
| Child | Access only approved content | Any mode with a restricted policy |
| Guest | Easy, limited access | Simplified or analog |
| Mobile viewer | Touch navigation and quick editing | Device-adapted |

Presentation modes are independent of permissions. Children may use any authorized presentation mode. A profile can choose a different presentation on each device.

## 3. Priorities

P0 = required for Android TV MVP; P1 = near-term Android expansion; P2 = future. Performance targets are proposed and require real-device validation.

| ID | Requirement | Priority |
| --- | --- | --- |
| F01 | Import and manage M3U/M3U8 and compatible Xtream Codes sources | P0 |
| F02 | Live TV, movies, series and XMLTV EPG | P0 |
| F03 | Analog, simplified and complete modes | P0 |
| F04 | Custom categories, favorites, sorting and channel numbers | P0 |
| F05 | Independent profiles | P0 |
| F06 | Parental controls and protected administration | P0 |
| F07 | Per-profile audiovisual preferences | P0 |
| F08 | Persistent progress and Continue Watching | P0 |
| F09 | Smart start, last channel and reconnect | P0 |
| F10 | Device-dependent launch on power-on | P0 feasibility spike |
| F11 | Touch UI and tablet-based organization | P1 |
| F12 | Secure backup and restore | P1 |
| F13 | Optional sync and device linking | P2 |
| F14 | iOS, iPadOS and tvOS | P2 |
| F15 | Roku (second platform, after Android; owner decision) | P2 |

## 4. Functional requirements and acceptance criteria

### F01 — IPTV sources

- Add, edit, disable and remove authorized sources. Import M3U via file or URL and connect via compatible Xtream Codes APIs.
- Parse/import in the background; show progress and recoverable errors, allow cancellation, preserve the last good catalog on failure.
- Associate XMLTV programs by channel ID; support manual mapping when IDs differ.
- Never record passwords or credential-bearing URLs in logs, analytics or version control.
- **Acceptance:** import two authorized test sources, refresh one without losing custom ordering, report a failed refresh without corrupting the previous catalog.

### F02 — Library and playback

- Live TV, movies, series and program guide; search, favorites, recents and details, all restricted by the active profile policy.
- EPG with now/next, local time, grid and a clear missing-data state.
- Live: quick channel switching, transient information and recoverable errors. VOD: play/pause, seeking where supported, audio and subtitle track selection.
- Series: seasons, episodes, per-episode progress and optional autoplay of next episode.
- **Acceptance:** play representative authorized streams, navigate EPG by remote, handle inaccessible streams without freezing.

### F03 — Presentation modes

See [Interaction and Remote Control Specification](INTERACTION.md) for detailed mappings, input states, focus and verification criteria.

**Analog:** full-screen video without permanent menus or large channel grids. A brief, configurable overlay appears after changing channels or categories.

| Remote key | Proposed action |
| --- | --- |
| Left / Right | Previous / next visible category |
| Up / Down | Previous / next channel within the category |
| OK | Toggle information |
| Long OK | Channel actions where supported |
| Back | Simplified menu, subject to permissions |
| Number keys (if present) | Tune to a custom channel number |

On category changes, restore its last authorized channel where possible; otherwise choose the first authorized channel. Skip empty categories; configurable wraparound. No essential action depends on number keys or long-press support; provide an accessible menu alternative.

**Simplified:** curated categories, favorites, recents, movies, series and guide, without overwhelming menus. **Complete:** full permitted catalogs, search, filters, editing and administration.

**Acceptance:** navigate categories and channels using only the directional pad, start viewing with minimal steps and recover the selected profile and channel after restart.

### F04 — Channel organization

- Create, edit, rename, delete and reorder personal categories; hide provider categories.
- A channel may appear in multiple categories. Edit local names, logos and numbers; reorder, hide and favorite channels.
- Custom organization never alters the source. Hiding is not authorization or deletion.
- Preserve stable identities through refresh, handle duplicates and unavailable channels, and require review for ambiguous mappings. Do not reauthorize blocked content.
- **Acceptance:** change a stream URL while preserving its identity; refresh and retain names, favorites, membership and ordering. A temporary missing source must not erase preferences.

### F05 — Profiles

- Create, name, edit and remove administrator, standard, restricted/child and guest profiles.
- Keep catalog visibility, favorites, categories, history, last channel and VOD progress separate.
- Store mode, text size, interface language and device-specific start behavior; support a default profile.
- On profile changes, stop previous playback and clear sensitive UI before applying the new policy. Confirm deletion and remove the selected profile's local data.
- **Acceptance:** two profiles watching the same title retain independent playback states and settings. A default profile must not bypass protected-profile authentication.

### F06 — Parental controls

- Restricted profiles use a **default-deny allowlist**: block adult content, unclassified items according to policy, and newly imported items until reviewed.
- Parents authorize channels, categories, movies and series. Apply age restrictions when classifications are trustworthy; provider labels are signals, not authoritative.
- Denials take precedence. New content in an approved category is not automatically approved.
- Hide restricted content from search, EPG, artwork, suggestions, favorites, recents and history. Check authorization again immediately before playback, including deep links and restored sessions.
- Protect administrator settings and access to protected profiles with PIN/password; rate-limit attempts, reauthenticate for sensitive operations and lock after inactivity.
- Protect source changes, policy modifications, restores and transitions into protected profiles.
- **Acceptance:** inject an adult/unclassified test item into a refreshed playlist; prove that a restricted profile cannot discover or play it via UI, direct link, favorite, history or restore. Wrong PIN cannot modify policy. ANALO secures its own content, not other apps on the device.

### F07 — Audiovisual preferences

- Preferred and fallback audio language; original audio if available.
- Subtitles off, on or forced-only, preferred language and style/size where supported.
- Aspect ratio, VOD speed, overlay duration, next-episode autoplay and optional device overrides.
- Distinguish temporary session adjustments from explicit per-content and per-profile settings.
- **Acceptance:** enable subtitles on profile A, switch to B with subtitles off, and verify B does not inherit A's selection. Return to A and recover its preferences. Burned-in subtitles cannot be disabled.

### F08 — Continue Watching

- Persist position, duration, status, last-played time and audio/subtitle selection per profile/content (individual episodes).
- Checkpoint every five seconds during playback and on pause, seek, content switch, navigation and lifecycle events; use transactional local storage.
- Offer Resume from saved position or Start over; opening a detail page must not reset progress.
- Sort Continue Watching by recent activity; show one card per series with season/episode. Allow marking watched/unwatched and removing a card without affecting other profiles.
- Proposed thresholds: show after 15 seconds watched, mark complete at 95% or natural end; tune after testing. Distinguish current position from maximum reached so rewinding is supported.
- **Acceptance:** kill/restart the app or power-cycle after checkpointing; resume near the last settled position (target <=10 seconds lost in typical conditions). URL changes must not reset stable content IDs. Non-seekable streams show a limitation without overwriting stored progress with zero.

### F09/F10 — Smart start

- Per-device startup options: last permitted profile, safe default profile or selector; last channel, fixed channel, menu, favorites, or Continue Watching.
- Optional full-screen startup and restoration on opening/resuming. If the saved channel is unauthorized/unavailable, choose a safe alternative or prompt.
- Launch on power-on only when supported by system/device settings. Distinguish standby wake from cold boot; make the option reversible. No launcher replacement or permissions without consent.
- **Acceptance:** test cold boot, standby, app close and network recovery on Xiaomi. Unsupported auto-launch is explained; manual launch restores the authorized state. Never bypass PIN. Reconnect is bounded and cancelable.

### F11–F14 — Expansion

- Android mobile/tablet: responsive touch layouts, landscape/portrait, fast editing and drag ordering; remote organization after device linking.
- Versioned backup/import of selected profiles, preferences and progress; exclude credentials by default.
- Optional sync: secure one-time device linking, review/revoke access, offline operation. Profile isolation and authenticated parental changes apply across devices.
- Apple: validate feature parity, codecs, captions, controls, app distribution and startup constraints; no universal auto-launch assumption.
- Roku (F15): second official platform by owner decision. Native BrightScript/SceneGraph client that follows the same DESIGN, INTERACTION and authorization rules, claims only features Android has shipped, and stays local-first with optional sync. Plan in [ROKU.md](ROKU.md); strategy in [MULTIPLATFORM.md](MULTIPLATFORM.md).

## 5. Non-functional requirements

- **Accessibility:** legible at viewing distance, visible focus, target WCAG AA contrast, complete remote navigation and large touch targets.
- **Performance (provisional targets):** warm launch to usable local UI <=3 s; channel-switch latency p95 <=3 s on controlled streams, with provider/network latency measured separately. Test catalog of 10,000 channels and 50,000 VOD records; use pagination and avoid UI-thread imports.
- **Reliability:** bounded retries, transactional writes, tested schema migrations, recoverable source failures.
- **Privacy:** local-first, opt-in diagnostics without credentials or URLs, selective export/delete under profile permissions.
- **Compatibility:** physical Xiaomi TV Box and Android tablet; representative HLS, MPEG-TS and VOD sources, codecs and multiple languages; document unsupported cases.
- **Distribution:** no bundled unauthorized content; verify store requirements when publishing. License is an owner decision.

## 6. Roadmap and release gates

1. Android TV feasibility spike: import, playback, D-pad, persistence and Xiaomi auto-start investigation.
2. Android TV MVP: F01–F10; household usability and parental tests with synthetic or authorized content.
3. Android tablet/mobile: shared domain, touch UI, backup and regression tests.
4. Optional sync and remote administration; threat modeling.
5. Roku (separately implemented, native), after feasibility validation of Phase 0 in ROKU.md.
6. Apple platforms after feature feasibility checks.

### MVP release gates

- Analog profile can start, switch and recover channels without browsing a large catalog.
- VOD progress, audio, subtitles and favorites survive profile switches and restart.
- Default-deny and restricted-content playback tests pass, including newly imported items.
- No secrets in logs, unencrypted backups or version control.
- Failed catalog updates preserve previously imported data.
- Actual boot/wake behavior and limitations documented on the target device.

## 7. Open decisions

- Exact Xiaomi model and OS version; minimum Android versions.
- Brand clearance and repository license.
- Authorized test sources, real catalog sizes and supported formats.
- Visual identity, wraparound behavior and completion thresholds.
- Regional age-rating rules, secure PIN recovery and guest policy.
- Distribution strategy, sync provider and costs. Platform order is decided: Android, then Roku, then Apple. Open for Roku: BACK-key behavior at the app root, how the user enters IPTV source details, sync feasibility gaps, logo source and wordmark font (see ROKU.md).

See [Architecture and technology stack](ARCHITECTURE.md).
