# ANALO — Development Workflow and Preview Environments

Status: Proposed workflow; an Android TV foundation (Milestone 1) now exists and the commands in section 6 were verified. Everything else remains proposed. The commands and CI jobs below become usable after the Android project is implemented. Creating a branch alone does not start an emulator or deploy anything.

## 1. Branch strategy

- `main`: stable, reviewed releases. The current documentation baseline is not a production build.
- `develop`: integration branch for the next version.
- `feature/<topic>`, `fix/<topic>`, `docs/<topic>`: short-lived branches created from current `develop`.
- `hotfix/<topic>`: exceptional urgent stable bugfix, branched from `main` and propagated to `develop`.

```mermaid
flowchart LR
    F[feature or fix branch] -->|PR and checks| D[develop]
    D -->|release candidate PR and owner review| M[main]
    M -->|approved tag/release| R[stable artifact]
    M -->|urgent fix| H[hotfix branch]
    H -->|reviewed PR| M
    H -->|backport| D
```

Keep code changes off `main`. During initialization, add repository-wide guidance to `develop` first and open a reviewed PR to align stable docs. Prefer squash merge to `develop` for feature work; choose a consistent release strategy for `develop` to `main` (merge commit recommended to preserve branch ancestry). Never force-push shared branches.

Recommended GitHub configuration (owner decision): require PR before merging `main`, block deletion/force pushes, require status checks once CI exists, and optionally protect `develop`. Avoid requiring a second person to approve if the owner currently works alone. Require independent review where collaborators are present. Do not change repository settings without owner approval.

Example:
```bash
git clone https://github.com/vinixio/analo.git
cd analo
git fetch origin
git switch develop
git pull --ff-only origin develop
git switch -c feature/analog-mode
# implement and verify
git add <changed-files>
git commit -m "feat: implement analog navigation"
git push -u origin feature/analog-mode
# Open a PR against develop on GitHub.
```

## 2. Local Android development and preview

Install Android Studio with Android SDK, compatible JDK and Android Emulator; use Android Studio Device Manager to create a virtual TV device with an available Android TV system image, plus phone and tablet AVDs. Configure the SDK/Gradle according to the implemented project. Hardware acceleration/virtualization and adequate RAM/storage are important. A remote coding session may not provide GPU, KVM or GUI access: inspect the environment before promising a live emulator.

Suggested targets (choose available system images):

| Target | Purpose |
| --- | --- |
| Android TV 1080p / TV 16:9 | D-pad, focus, viewing layout, overlays, analog mode |
| Android phone | Touch, portrait, landscape |
| Android tablet | Large-screen adaptive UI and management |
| Physical Xiaomi TV Box | Actual boot/wake, decoder/audio/subtitle/remote/network behavior |

From an existing Android project:
1. Check out the desired feature branch or `develop`.
2. Open project in Android Studio and sync Gradle.
3. In Device Manager create/boot the target AVD; select it and Run the debug variant.
4. Use emulator controls/keyboard D-pad where supported. Re-run/apply compatible changes when editing; check focus, back and profile isolation.
5. Build previews using Compose `@Preview` for deterministic screen states; run interactive previews or deploy to the emulator where available.

For command-line workflows, use the SDK emulator and ADB:
```bash
emulator -list-avds
emulator -avd <your-tv-avd>
adb devices
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
# After the project layout and APK path exist:
adb install -r <debug-apk-path>
adb shell input keyevent KEYCODE_DPAD_RIGHT
adb shell input keyevent KEYCODE_DPAD_CENTER
adb exec-out screencap -p > screenshot.png
```
Gradle task names and paths depend on the actual modules/variants; update examples when implemented. Emulator playback and decoder behavior may differ from physical devices. For device testing, use authorized streams and follow the system's supported ADB connection flow; never expose debug ADB publicly.

## 3. Development vs stable installs

Use a distinct debug/development application ID suffix (proposed `.dev`) and a clear launcher label such as "ANALO Dev" once the Android build exists. Give development and stable installs independent app data (Room, DataStore, PIN, providers), so debugging/migrations cannot overwrite household settings in the regular app. Use debug-only fixture injection; no bundled real IPTV credentials or unauthorized content. Never use production signing credentials for dev.

An emulator is a device, not a deployment associated with a Git branch. It runs whatever built APK you install. Keep separate AVDs/snapshots when testing incompatible versions; document the branch and commit SHA visible in dev builds, screenshots and test artifacts.

## 4. Planned CI and preview artifacts

Add GitHub Actions only once runnable code exists. Initial CI jobs should:
- Run on PRs to `develop` and `main`, and pushes to `develop`.
- Use a compatible pinned JDK, Gradle wrapper validation, Gradle caching and least-privilege permissions; avoid secrets in PRs and pin trusted action versions.
- Run formatting/lint, unit tests and Android debug build. Upload test reports and development APK with the commit SHA; no stable signing or production release on develop.
- Later add instrumented smoke tests with Android emulator runner or Gradle Managed Devices on a compatible, accelerated runner. Check if a suitable Android TV image is supported; fall back to local/physical TV checks when it is not.
- Capture UI screenshot artifacts of analog screen/overlay, profile selector, continue watching, parental lock/error and tablet screens with test fixtures. Publish only synthetic data and no secret-bearing URLs.

GitHub Actions can produce an installable artifact and screenshot/recording evidence per PR. It is not a persistent interactive hosted Android emulator by itself. A live browser-accessible Android lab requires explicitly provisioned infrastructure or a supported remote-device service, and security/cost review. Do not promise this capability before it exists. Running locally in Android Studio is the lowest-complexity starting option.

No CI workflow, APK or emulator has been provisioned yet. When code is introduced, agents must distinguish a static Compose preview from runtime screenshots and state what checks actually ran.

## 5. PR acceptance and release gates

- Describe change and PRD IDs, screenshots/recording if UI changed, test commands/results, and any gaps.
- For UI: English/Spanish, focus/keyboard, Back behavior, loading/empty/error/denied states, no overlap/clipping. Use synthetic data.
- For playback: actual seek/progress persistence, audio/subtitle preference isolation, reconnect and provider refresh; exercise authorization and source failures.
- On physical Xiaomi: validate standby/cold boot, automatic launch feasibility, remote quirks, network recovery and codec/audio track matrix; emulator alone cannot prove those.
- Merge tested changes to develop through PR. Cut release candidate only after accepted integration, hardware smoke and owner review.
- Promote develop to main via approved PR. Tag stable releases and publish signed packages only with owner approval. No release automation should bypass approval.

## References

- [Android Studio: Create and manage virtual devices](https://developer.android.com/studio/run/managing-avds)
- [Android Emulator](https://developer.android.com/studio/run/emulator/)
- [Jetpack Compose previews](https://developer.android.com/develop/ui/compose/tooling/previews)
- [GitHub protected branches](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-protected-branches/about-protected-branches)

## 6. Verified commands (Milestone 1)

Toolchain actually used: JDK 17 (Temurin), Gradle 9.9.4 wrapper, Android Gradle Plugin 9.5.3, Kotlin 2.5.0, Compose BOM 2026.12.00, compileSdk 37.1 (required by Compose 1.13.1), minSdk 26, targetSdk 36. Set `sdk.dir` in an untracked `local.properties` or `ANDROID_HOME`.

```bash
./gradlew :core:domain:test :apps:android:lintDebug :apps:android:assembleDebug
adb install -r apps/android/build/outputs/apk/debug/android-debug.apk
adb shell am start -n app.analo.dev/app.analo.android.MainActivity
```

The debug build installs as `app.analo.dev` ("ANALO Dev") with data separate from a future stable `app.analo`. Debug builds include imaginary synthetic channels (`src/debug`); release builds ship no content. Runtime screenshots from the Android TV emulator (API 36, x86_64) are in `docs/screenshots/milestone-1/`.

## 7. Milestone 2 notes

- Modules: `:core:domain` (catalog, analog navigation, source config, profile/authorization), `:core:providers` (M3U parser, Xtream Codes client, importer; pure JVM, tested through an injected `HttpFetcher`), `:core:designsystem`, `:apps:android`.
- Settings > IPTV source lets an administrator define one source. A new source replaces the saved one only after a successful import; a failed refresh keeps the previous catalog. Stored credentials are AES-GCM encrypted with an Android Keystore key; the form clears after saving and never re-displays secrets.
- Cleartext HTTP is permitted (`network_security_config.xml`) because user-provided IPTV sources frequently use it. HTTPS is preferred; certificate checks are untouched. ExoPlayer follows http/https cross-protocol redirects for the same reason.
- Debug builds without a configured source show imaginary channels mapped to public HLS developer test streams (Apple bipbop, Mux test stream). Release builds ship no content.
- Emulator testing without a real provider: serve a synthetic M3U or Xtream-style JSON from the host and point the app at `http://10.0.2.2:<port>`.
- Known gaps: no PIN gate on Settings yet (only the single local administrator profile can open it), no profile switcher UI, last-channel persistence uses SharedPreferences (Room arrives with the catalog work), only live channels are imported, and the text fields use the value-based `BasicTextField` that Compose has deprecated.

## 8. Profiles and administrator PIN (Milestone 2b)

- Profiles are stored locally (max 8). Roles: Administrator, Standard, Child, Guest. Child and Guest are default-deny: they see no channels until parental administration (Milestone 4) allows content. Presentation never grants privileges.
- The administrator PIN is 4-8 digits, hashed with PBKDF2WithHmacSHA256 (150,000 iterations, per-install salt). Wrong attempts are rate-limited: 5 free attempts, then a 30 s lock that doubles up to 15 min, persisted across restarts. The unlocked session is memory-only and expires after 5 minutes of inactivity.
- Settings and profile management are administrator-only but not PIN-protected (owner decision). The PIN protects parental controls and switching into a PIN-protected administrator; leaving an administrator locks the session. The last administrator cannot be removed; removal asks for confirmation.
- Verified on the Android TV emulator (API 36), not on physical hardware: PIN creation, wrong-PIN error, PIN on relaunch, Child profile showing an empty state, and the PIN being required to return to Admin. Screenshots: `docs/screenshots/milestone-2b/`.
- Not yet verified at runtime: the 5-attempt lockout on a device (covered by unit tests only) and the Spanish UI.
- Known limitations: the PIN does not protect against someone with ADB or root access to app storage; if the PIN is forgotten, the only recovery is clearing app data (this also removes the source). Preferences are in SharedPreferences until Room arrives.

## 9. Movies, durable progress and preferences (Milestone 3)

Traceability: PRD F07 (audiovisual preferences) and F08 (Continue Watching); ARCHITECTURE.md section 6.

- **Movies:** Xtream sources also import `get_vod_categories` / `get_vod_streams` (ids `xt:vod:<stream_id>`, never derived from URLs; locators stay in `ImportedCatalog`). A failing VOD endpoint never breaks live import. M3U has no VOD distinction, so M3U sources list no movies. Movies go through the same default-deny filter as channels, and the locator is resolved only after re-checking the current profile.
- **Progress (domain, pure):** `CheckpointWriter` serializes writes, throttles to one per 5 s, accepts samples only from the active session id, ignores a transient zero over a valid position, never writes non-seekable media and never treats an unknown duration as watched. `ProgressRules`: visible after 15 s, complete at 95% or natural end, `maxPosition` kept so rewinding works. `ResumePolicy` clamps to the duration; completed or barely started content starts from the beginning. Only `ProgressActions.startOver` resets a position.
- **Storage:** `ProgressDb` (SQLite, one atomic upsert per write, keyed by profile + content) behind `ProgressService`, which runs every read and write on one thread in call order, so an exit flush always lands before the next read.
- **Player:** with controls hidden, directions only reveal them and OK toggles play/pause; with controls visible, seeking (10 s) works only on the focused timeline. BACK closes controls, then leaves the player and flushes. Flush also happens on pause, seek, end, content switch and `ON_STOP`.
- **Preferences:** per-profile audio and subtitle language codes (`MediaPrefsStore`), applied through `TrackSelectionParameters`; an explicit choice in the player is saved for that profile only.
- **Focus fix:** closing a PIN dialog used to leave the remote with no focus. `MainActivity` now recovers focus and the quick menu restores its last item.

### Verified (Android TV emulator, API 36 - not physical hardware)

Against a synthetic local Xtream server redirecting to open-licensed public media (Blender "Big Buck Bunny" MP4, Apple's public bipbop HLS test stream); no media or credentials are bundled:

- Movies list, detail page, playback, controls hidden vs revealed (no invisible seek), +10 s seeking, pause.
- Hard process kill during playback (`am force-stop`): Continue Watching showed 1:36 where playback was at about 1:34-1:37, and Resume continued from 1:36.
- A subtitle choice made in the player was applied automatically after a restart.
- A Child profile sees no movies and no Continue Watching cards.
- Error state for an unplayable movie (localized, no URL shown).

Screenshots: `docs/screenshots/milestone-3/`. Commands: `./gradlew clean :core:domain:test :core:providers:test :apps:android:lintDebug :apps:android:assembleDebug :apps:android:assembleRelease` (BUILD SUCCESSFUL, 46 unit tests).

### Known limitations

- No power-cycle or Xiaomi TV Box testing; seek step and overlay timing (3 s) are unvalidated proposals.
- Audio selection is cycled between device default, English and Spanish and was not verified against a real multi-audio file; only subtitles were observed at runtime. Forced-only subtitles and per-content overrides are not implemented.
- Progress is keyed by stable content id, but a source refresh that changes ids is not yet reconciled.
- Series are covered in section 11. Mark watched/unwatched, Start over and Remove were verified by unit tests and visible controls, not each exercised on the emulator.
- Returning from the player restores the detail page but not the exact originating shelf card.
- The Spanish UI was not reviewed at runtime.
- The `media_prefs` and profile stores are still SharedPreferences; Room is deferred.

## 10. Parental administration (Milestone 4, part 1)

Traceability: PRD F06; ARCHITECTURE.md sections on policy and default-deny.

- **Who and how:** only an Administrator profile sees "Parental controls" in the quick menu. Opening it and every change require the admin PIN session (re-prompt on expiry). Non-administrators have no entry point and `setVisible` refuses them.
- **Model:** `PolicyEditor` (pure, tested). Restricted profiles (Child, Guest) are default-deny: visible means explicitly allowed. Open profiles (Standard) see everything unless explicitly denied. Allowing clears a denial, so the last decision wins. Administrators are never managed.
- **Granularity:** per item (channel or movie), or "allow/hide all" for a category. Approving a category approves only the items it contains now; items imported later stay hidden until reviewed. The screen states each item's status in words ("Allowed"/"Hidden"), not by marker alone.
- **Enforcement:** unchanged central filters apply to the live list, movies, Continue Watching and the pre-playback check. Acceptance test: an item injected by a refreshed playlist is invisible to an approved Child profile (`ProvidersTest`).

### Verified (Android TV emulator, API 36 - not physical hardware)
Kid started at "0 of 4 allowed". After the PIN, one movie was allowed: Kid's Movies shows only that film; its quick menu has no Parental or Settings entries. Screenshots: `docs/screenshots/milestone-4a/`.

### Known limitations
- No age ratings or adult-content flags yet (provider labels are only signals); no search, favorites or history to filter yet.
- Hiding an item does not yet stop a player already open in that profile mid-session (the check runs at entry and before playback).
- Items are shown per category; there is no bulk "allow everything" for the whole source, and no review queue for new content.
- Series are manageable per series since section 11. Spanish UI not reviewed at runtime.
- Emulator only; the Xiaomi TV Box is untested.

## 11. Series and episodes (Milestone 4, part 2)

Traceability: PRD F02 (series), F06 (parental), F08 (one Continue Watching card per series); DESIGN.md "series shelf groups to the next/current episode".

- **Import (Xtream only):** `get_series_categories` and `get_series` are imported with the catalog (ids `xt:series:<series_id>`). Seasons and episodes come from `get_series_info&series_id=` **on demand** when a series is opened (ids `xt:episode:<id>`), then cached until the next catalog import. Locators `$base/series/<user>/<pass>/<episode_id>.<ext>` stay private (`ImportedCatalog`, `SeriesDetailResult`; both have redacted `toString`). Any series failure leaves live and movie import untouched; a failed detail load shows a localized error with Retry. M3U sources have no series.
- **Authorization:** default-deny by series id (`Authorization.filterSeries`); episodes inherit the series decision (`canAccessEpisode`), an episode id never authorizes anything on its own. Checked when the list is built, when a series or episode is opened, and again when the player URL is resolved.
- **Progress:** per episode, through the existing `CheckpointWriter`/`ProgressStore`. `SeriesContinueWatching` (pure, tested) yields one card per series: the most recently played meaningful episode if in progress; otherwise the next episode (in season/episode order) that is not completed after a completed one; none when the series is finished or the card was removed. Because progress is keyed by episode id only, `SeriesPrefs` remembers per profile the last 20 played series ids so Continue Watching knows which details to load.
- **UI:** quick menu "Series" -> series list (Continue shelf + categories) -> series page (Resume/Start over or next episode, remove from Continue, seasons, episodes) -> episode page (Play/Resume, Start over, Mark watched/not watched) -> existing VOD player. BACK goes one level up; the player returns to the episode page. Focus: first card on entry, last series restored on the list, last episode restored on the series page, Retry/Back while loading or failed.
- **Parental:** series appear as groups (kind "Series"); allow/hide per series or for the whole category. Episodes follow their series.
- **Debug fixture:** debug builds without a source show one synthetic series ("Harbor Tales") over public test streams.

### Verification

`./gradlew clean :core:domain:test :core:providers:test :apps:android:lintDebug :apps:android:assembleDebug :apps:android:assembleRelease` passes. Unit tests cover series authorization, the one-card-per-series rules, Xtream series parsing, private locators and failure isolation.

**Not verified at runtime:** no emulator or device was used for this change. D-pad focus, the player flow and the Spanish UI are untested on screen.

### Known limitations

- Episodes are not auto-advanced; there is no "next episode" prompt at the end of playback.
- Continue Watching needs the series details, so opening the Series list fetches up to 20 recently played series' episodes (cached; failures just omit that card). Progress of a series never played on this install is not discovered.
- No series artwork, plot, cast or ratings; episode titles come from the provider as is. A season missing from provider data is not synthesized.
- Series that the catalog refresh removes keep their saved progress but disappear from Continue Watching.
- Mark watched works per episode, not for a whole season or series.
- Series Continue Watching is shown on the Series screen only (there is no combined Movies + Series home yet).
- Emulator and Xiaomi TV Box testing pending.
- Mid-session hiding is now rechecked (see section 11) but only unit-tested, not runtime-verified.
- Bulk and review queue: see section 11.
- Series are not imported yet, so they cannot be managed. Spanish UI not reviewed at runtime.
- Emulator only; the Xiaomi TV Box is untested.

## 12. Review queue, live policy recheck and bulk actions

Traceability: PRD F06 ("newly imported items until reviewed").

- **Review queue:** `ReviewQueue` (pure, tested) computes `pending(catalogIds, reviewed)`. `ReviewStore` persists a device-wide set of reviewed content ids. An import never marks anything reviewed; only an allow or hide decision from the Parental screen does. Restricted profiles keep not seeing pending items through default-deny. The Parental screen shows a "New content" group first, and each profile entry shows "N new". Reviewed ids that left the catalog are pruned, except when the catalog is empty (a failed import cannot make items look new again).
- **Live recheck:** `PlaybackGuard.recheck` (pure, tested) is evaluated on every policy, profile or catalog change. If the active profile can no longer access the open movie, the player and detail page are closed and the app returns to Movies. The live player URL is re-resolved when the active profile's policy changes, so a hidden channel stops (the live list moves to another authorized channel or none).
- **Bulk actions:** "Allow everything in this source" and "Hide everything" per profile, each behind a confirmation screen whose initial focus is Cancel; BACK also cancels. They mark all items reviewed.

### Verification
`./gradlew clean :core:domain:test :core:providers:test :apps:android:lintDebug :apps:android:assembleDebug :apps:android:assembleRelease` passes. Runtime (emulator/device) behavior and D-pad focus were NOT verified; they are reasoned from code only.

### Known limitations
- The reviewed set is device-wide, not per profile or per source: deciding for one profile removes the items from "New content" for all. Existing installs will see the whole current catalog as new once.
- Live-channel stop relies on the existing list normalization and URL re-resolution, not a dedicated UI test.
- Series are not covered.

## 13. Emulator verification of series, review queue and parental flow

Android TV emulator (API 36), not physical hardware; synthetic local Xtream server (live, movies, one series with 2 seasons) redirecting to public test streams. Screenshots in `docs/screenshots/milestone-4b/`.

Verified: Series entry and list; series page with seasons and episodes; episode playback; one Continue Watching card per series after a hard process kill (S1 - E1 - 0:40); Parental screen per-profile "N new" count, "New content" group, bulk actions, Series groups; "Allow all new content" clears the group and focus recovers; a Child profile then sees the allowed series and live channel, and its menu has no Parental or Settings entries.

Not verified at runtime: hiding an item while a restricted profile is playing it (live recheck), Spanish UI, auto-advance, physical device.

Observations: the first key press after a cold start can land before the quick menu has focus; with a long list, initial focus on the "New content" group scrolls the bulk buttons partly under the header. A series that only had progress below the 15 s visibility threshold shows no card by design.

## 14. Favorites (PRD F04, per profile)

- **Domain** (`core/domain/.../favorites/Favorites.kt`, pure and unit-tested): a per-profile list of `ContentId` (channels, movies, series), newest first, bounded to 500. Favorites are a preference, never a permission: every read goes through `Authorization`, so a favorite that becomes hidden/denied (or is not explicitly allowed for a Child/Guest profile) disappears from every surface and returns if it is allowed again. Adding re-checks authorization too (default-deny).
- **Storage**: `FavoritesPrefs` (SharedPreferences `favorites_prefs`, key `fav:<profileId>`, ids only, synchronous `commit()`). No secrets or URLs.
- **Live TV**: a virtual "Favorites" category (`analo:favorites`, localized label) is the first category only while it has authorized channels; it is reached with the usual LEFT/RIGHT category navigation. Channels keep catalog order. Toggle the current channel from the quick menu ("Add/Remove channel to/from favorites"), or with a long press on OK (optional shortcut; a short press still toggles the info overlay and key repeats are ignored). A short confirmation banner is shown.
- **Movies / Series**: "Add to favorites" / "Remove from favorites" on the movie page and the series page; a "Favorites" shelf appears above the categories (after Continue watching) only when non-empty. Initial focus is the first card of the first visible shelf; focus restore on the series list still targets the last opened series.
- Strings exist in English and Spanish. Hiding channels per profile (F04) is not implemented here.

**Not verified at runtime:** no emulator or device was used for this change (it was in use by another process). D-pad focus, the long-press shortcut, the banner and the Spanish UI are verified only by unit tests and successful builds.

Known limitations: removing a channel from favorites while watching it inside the Favorites category makes navigation fall back to the first remaining channel (or the first regular category); favorites of a deleted profile stay in `favorites_prefs` (ids only); no manual reordering of favorites; the banner is not announced beyond a polite live region.
## 15. Program guide (EPG)

- Domain (`core/domain/.../epg`): `Program`, `NowNext`, `EpgRules` (ordering, overlap handling, bounded retention: 2 h past, 36 h future, 48 programs per channel; now/next from an injected clock) and `EpgGuide`, whose `authorizedFor(profile, policy)` drops every channel the profile may not access (default deny).
- Provider (`XtreamEpg`, `CatalogImporter.loadEpg`): Xtream `get_short_epg&stream_id=` per channel, base64 titles/descriptions, `start_timestamp`/`stop_timestamp`. Requests are bounded (60 channels, 4 concurrent). Any failure yields no data for that channel; live TV never depends on the guide. M3U sources have no guide. Credentials and URLs are never logged.
- App: the channel-change overlay shows now/next for the tuned channel (requested 400 ms after tuning, so fast zapping does not flood the server). Quick menu > Program Guide opens a D-pad list of the current category's channels with current and next program and local time; OK tunes the channel, BACK returns to the menu. Missing data reads "No guide data". The guide is only requested for, and only kept for, channels the active profile may access, and is re-filtered when the policy or profile changes.
- Tests: `:core:domain:test` (`EpgTest`), `:core:providers:test` (`EpgTest`) with synthetic fixtures.

### Known limitations

- Runtime behavior on an emulator or device was not verified for this change; only unit tests, lint and builds were run.
- XMLTV (`xmltv.php`) is not implemented; only Xtream short EPG. Debug fixture channels have no guide.
- The guide lists one category at a time (the current one), not a time-grid; the cache is in memory only and is dropped on a catalog refresh.

## 16. Spanish runtime review

Reviewed on the API 36 TV emulator (not on the Xiaomi TV Box) with the per-app locale set to Spanish
(`adb shell cmd locale set-app-locales app.analo.dev --locales es`), covering the quick menu, Settings, Profiles,
Movies, movie detail, player controls, Series (list, page, seasons), Parental controls, the PIN dialog and the Program Guide.

Fixed:

- Stale PIN copy: Settings and profile management no longer require the PIN (the PIN protects parental controls,
  PIN changes and the administrator profile).
- Stale note that parental administration was "not available yet".
- Role naming: the Child role is "Infantil" everywhere (two strings said "Niño").
- Plurals: "1 de 1 permitidos" and "1 nuevos" now use `<plurals>` keyed on the total.
- The virtual "Favorites" category leaked into the parental groups (English name, duplicated channels); it is now excluded.
- Removed the disabled "Live TV — Not available yet" placeholder from the quick menu (it duplicated "Return to live").

Not reviewed: larger font scales, and any screen not listed above.

### Large font scale and favorites shelves

Checked on the API 36 TV emulator with the system font scale at 1.3 and 2.0 (not on the Xiaomi TV Box):

- Quick menu and Settings read correctly and scroll at 2.0.
- The PIN dialog overflowed at 2.0 ("Borrar" wrapped, "Cancelar" was clipped). It now widens with the font scale and scrolls;
  at 1.0 its dimensions are unchanged.
- The movies "Favoritos" shelf appears after adding a movie from its detail page ("Añadir a favoritos" becomes "Quitar de favoritos").

Still unchecked at large font scales: the parental group list, player controls and the series page.

## Demo catalog (debug builds only)

Debug builds no longer load the synthetic fixture channels by default: with no IPTV source configured they behave like release builds and show the "No IPTV source yet" screen (administrator: button to Settings; other profiles: neutral message). To get the fixtures for emulator work, create the opt-in marker once: `adb shell run-as app.analo.dev touch files/demo`, then restart the app.

## Roku development and test (planned; nothing exists yet)

Planning only. [ROKU.md](ROKU.md) describes the intended tooling: a Roku device in developer mode with the on-device debug console, VS Code with BrighterScript, the static analysis tool (a pass is required to publish), Rooibos unit tests and the shared fixtures from `shared/fixtures`. Roku Cloud Emulator availability for this project has not been verified; physical-device testing is part of the plan. `apps/roku/` and a `roku.yml` workflow with path filters are created only when Roku Phase 1 starts. None of this changes the Android workflow in this document.
