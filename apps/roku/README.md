# ANALO for Roku (scaffold)

Planning only: see [docs/ROKU.md](../../docs/ROKU.md). This folder holds a compilable skeleton; the product screens arrive
phase by phase. Roku never claims a feature before Android has shipped it.

## Build

Requires Node.js 22 or newer (the host-side test interpreter needs it).

```sh
cd apps/roku
npm ci
npm run lint     # type-check without producing a package
npm run build    # writes build/analo-roku.zip
```

## Domain rules and tests

`source/domain/` holds the pure business rules, re-implemented in BrightScript from the Android code (the source of
truth, `core/domain`): authorization (default-deny, deny wins, empty categories dropped), progress thresholds and
resume, favorites (500 per profile) and the PIN attempt limiter (5 free attempts, 30 s doubling to 15 min). PIN
hashing is not here (Phase 0 spike). The files are plain `.brs` with an `Analo_<Area>_<name>` prefix, take and return
associative arrays and arrays, and take the time as a parameter. They call no registry, UI or network API.

`npm test` runs `tests/run-domain.mjs and tests/run-providers.mjs`, which loads the domain and `tests/*.brs` into the
[`brs-node`](https://www.npmjs.com/package/brs-node) interpreter (BrightScript Simulation Engine, `executeFile` runs
synchronously in Node). The tests read the **same JSON files as Android's `ConformanceTest`**
(`shared/fixtures/authorization.json` and `progress.json`, mounted as `ext1:`). The limiter and favorites have no shared
fixture yet; their expectations in `tests/domainRules.brs` are copied from the Android unit tests. `m3u.json` belongs to the
parser stream and is not run here. The run fails if no result line appears, if a test fails, or if the count is zero.

**Why brs-node and not Rooibos.** Rooibos needs a device or an emulator that runs the channel; there is none in CI.
`brs-node` runs on Node with no Roku. `bsc` (the BrighterScript compiler) only type-checks and packages; it does not
execute. Rooibos specs can be added later for on-device runs and do not conflict with this layout.

**What it cannot verify.** `brs-node` is a community re-implementation of the BrightScript interpreter, not Roku's
firmware. A green run proves the rules match the shared fixtures under that interpreter. It does not prove behavior on a
real Roku: firmware number handling (Integer, LongInteger, Float, Double) and boxing, `roAssociativeArray` case
sensitivity (sets call `setModeCaseSensitive()`), memory and speed on low-end devices, SceneGraph, playback and the
registry are not exercised. The interpreter reports some values by their boxed names (`roInt`, `roString`), so the domain
checks types through `types.brs`. Treat on-device runs (developer mode, section below) as the final check.

## Run on your own Roku (developer mode)

1. Enable developer mode on the Roku and set a password. The key sequence and setup steps are in Roku's
   [Developer setup](https://developer.roku.com/dev/docs/developer-setup) page; follow that page, it can change.
2. Note the Roku's IP address (Settings, Network, About).
3. On a computer on the same network, open `http://<roku-ip>` in a browser, sign in with the developer password,
   choose the `build/analo-roku.zip` file and press Install. The app starts right away.
4. Re-install the same way after every build. This does not need the Channel Store or certification.

For wider testing there is a beta channel (a limited number of testers, limited lifetime, never public); see ROKU.md
section 9.

## Providers (`source/providers`)

Plain BrightScript, no SceneGraph and no networking, so it can run in a Task and in the host test runner.

| File | What it does |
| --- | --- |
| `M3uParser.brs` | Incremental M3U/M3U8 parser (`M3uParser_create`, `feed(chunk)`, `finish()`, or `M3uParser_parse(text)`). Same tolerance, ids, logo rule and 100,000-channel cap as Android `M3uParser.kt`. |
| `XtreamMapper.brs` | Pure mapping of parsed Xtream JSON (live, VOD, series list) to the same model (`Xtream_mapLive`, `Xtream_mapVod`, `Xtream_mapSeries`, or `Xtream_createMapper` for per-category fetches). The header comment lists what the HTTP layer must provide. |
| `ProviderUtil.brs` | Fingerprint (SHA-256 via `roEVPDigest` and `roByteArray`, first 8 bytes), `toIntOrNull`, URL encoding. |

Both builders accept `options.isCategoryVisible(categoryId, categoryName)`, called once per category, so hidden
categories are dropped before they are stored. Dropped M3U channels still reserve their ids and count towards the cap,
so ids never depend on what the household hides.

## Tests

```sh
cd apps/roku
npm test
```

`npm test` runs the BrightScript specs in `tests/` on the host with [brs-node](https://github.com/lvcabral/brs-engine)
(a community BrightScript interpreter), through `tests/run-store.mjs`. It prints `FAIL` lines, `INFO` lines (measurements) and a
`RESULT` line, and exits non-zero if any spec failed or the specs did not finish. Add `--verbose` for every line.

Limits, stated plainly:

- It proves the logic, not behavior on a Roku. `roRegistry` is simulated by the interpreter; real Registry size limits,
  zlib compression, `Flush()` durability and performance on a low-end device are **not** tested. The in-memory fake in
  `tests/FakeRegistry.brs` models flush-before-durable and a write that fails when full; that is our model, not Roku's.
- brs-node implements most but not all of the BrightScript runtime; a function that works here could still fail on
  firmware, and the reverse. Treat a pass as necessary, not sufficient.
- Name collisions: brs-node has no namespaces, so all store functions are prefixed `AnaloStore_`. The runner loads
  `source/store/*.brs` and `tests/*.brs` and **not** `source/main.brs` (the test `Main()` replaces it).
- CI (`.github/workflows/roku.yml`) runs `lint` and `build` only; it does not run `npm test` yet.
- Other Roku streams may pick a different runner or add their own specs; the shared `Main()` in `tests/Main.brs` will
  need one line per spec suite when branches merge.

## Storage (`source/store/`)

Persistence for profiles, parental policy, favorites, media preferences, source settings and playback progress, on top of the
Roku Registry (about 32 KB per app, zlib-compressed). Everything goes through a small adapter
(`RegistryAdapter.brs`: `read/write/delete/deleteSection/keys/sections/flush/spaceAvailable`), so tests use an in-memory fake.

```brightscript
store = AnaloStore_open(AnaloStore_createRegistryAdapter())   ' optional 2nd argument: config overrides
store.profiles.save({ id: "admin", name: "Admin", role: "Administrator", avatar: 0, startScreen: "Live" })
store.favorites.toggle("admin", "xt:live:123")
store.progress.put("admin", { contentId: "xt:vod:9", positionMs: 120000, maxPositionMs: 120000, durationMs: 600000, status: "InProgress", lastPlayedAt: 1766000000123&, hidden: false })
usage = store.budget.usage()   ' {usedBytes, budgetBytes, freeBytes, percent, level: "ok"|"warn"|"full"}
```

Every write returns `{ok, reason}` (`budget`, `write`, `flush`, `invalid`, `limit`, `readOnly`) and flushes once at the end of the
logical write. The store only persists. Authorization, the 15 s / 95 % progress rules and normalizing names stay in the
domain layer (source of truth: the Android code and `shared/fixtures`). Nothing in the store logs.

### Layout and encoding

Section names avoid dots (the host interpreter mishandles them; whether the device does is unknown), so they use `_`.

| Section | Keys | Encoding |
| --- | --- | --- |
| `a_m` | `v` schema version, `pl` profiles | `pl`: records joined by `;`, fields by `\|`: `id\|name\|role A/S/G/C\|avatar\|start L/M/S` |
| `a_p_<id>` | `pa` allowed, `pd` denied, `fv` favorites, `mp` media | id lists: packed content ids joined by `,`; `mp`: `audio\|subtitle` (empty = default / off) |
| `a_g_<id>` | one key per content item | key: packed id; value `pos,max,dur,flags,lastPlayedAt` in ms (`dur` empty when unknown; `flags` 0 in progress, 1 completed, +2 hidden) |
| `a_s` | `t`, `h`,`u`,`w` or `l` | source settings, **sensitive** |

Content ids are packed by replacing the provider prefix with one letter (`xt:live:` to `l`, `xt:vod:` `v`, `xt:series:` `s`,
`xt:episode:` `e`, `m3u:` `m`; anything else is `~` plus the raw id), and `% , ; \| newline` are percent-escaped.

Decisions:

- **Progress: one key per item, one section per profile.** A 5 s checkpoint rewrites about 45 bytes instead of re-serializing a
  4 KB blob, and deleting a profile is one section delete. The cost is per-key overhead, counted in the budget.
- **Bounded:** at most `maxProgressPerProfile` (default 100) items per profile. When the cap or the byte budget would be exceeded
  `put()` evicts first, in this order: corrupt records, hidden or completed items (oldest first, other profiles included only
  for byte pressure), then the profile's own oldest in-progress item. The item being written is never evicted, an unchanged
  record costs no write, and if eviction cannot make room the write is refused (`budget`).
- **Favorites:** newest first, at most 500 (Android parity); setting a longer list keeps the newest 500. A write that does not fit is
  refused, not truncated.
- **Policy:** a write that does not fit is refused and the previous policy stays (a half-saved deny list would be a safety bug).
  Both keys are checked together before either is written.
- **Source settings** are in their own section, never in a profile or sync section (`AnaloStore_isSensitiveSection`), are never
  logged, and `source.describe()` returns only kind, scheme, host and port. The Registry is not documented as encrypted, so
  this is separation and minimization, not protection (ROKU.md section 6 and 8).
- **Schema:** `v` is 1. A store written by a newer version opens read-only so it is never corrupted.

### Budget guard

`budgetBytes` defaults to 24,576 (24 KB, leaving 8 KB of the 32 KB). Usage is **estimated and uncompressed**: key bytes plus value
bytes plus 4 per entry plus section name plus 4 per section, summed over all `a_*` sections (orphans included). The platform
counts zlib-compressed data, so the estimate overstates real use; by how much is **not measured** (digit lists usually
compress well, but that is an assumption until measured on a device with `GetSpaceAvailable()`). The estimate is kept
incrementally and `store.budget.recount()` recomputes it from what is stored.

`store.budget.usage().level` is `ok`, `warn` (at 80 %) or `full`, for the UI to warn.

### Worst case (measured by `npm test`, `INFO` lines)

Per record: progress item 49 bytes; Xtream favorite 8 bytes (`l123456,`); M3U favorite 18 bytes (`m` + 16 hex + `,`); profile
about 60 bytes with a UUID id; source about 80 bytes.

| Scenario (5 profiles, 500 favorites each, a policy and media prefs each, one source) | Estimated bytes | vs 24 KB budget | vs 32 KB if zlib did nothing |
| --- | --- | --- | --- |
| Xtream ids, progress 100 items in total | 26,026 | 105 %, **does not fit** | 79 % |
| Xtream ids, progress 100 items per profile | 45,626 | 185 %, **does not fit** | 139 % |
| M3U ids (16 hex), progress 100 items in total | 51,026 | 207 %, **does not fit** | 155 % |

Of the first row: favorites are 20.5 KB (79 %), progress 5.1 KB, profiles and source 0.4 KB. With the default budget the
guard refuses what does not fit (in the M3U test, 3 of 5 lists) instead of overflowing; nothing is silently dropped.

So the full worst case does **not** fit the default budget, and the 500-favorites cap is the cause. Options for the owner
(none is applied; the cap stays at the Android value):

1. Measure the real compression ratio on a device first (Phase 0). Id lists are repetitive; if it is about 2:1 the first row
   uses roughly 13 KB of the platform's 32 KB and the budget can be raised.
2. Cap favorites at 200 per profile on Roku (about 1.6 KB per profile with Xtream ids); the cloud keeps the rest when signed in.
   This needs an ADR because the portable contract says 500.
3. Pack ids tighter: numeric ids in base 36 (about 25 % smaller) and M3U fingerprints as base 64 (about 30 % smaller).
4. Lower the per-profile progress cap from 100 to about 40 for households with many profiles.
npm test        # runs tests/brs/*.brs in the brs-node interpreter (BrightScript Simulation Engine), Node 20+
```

`tests/run-domain.mjs and tests/run-providers.mjs` stages `source/providers`, `tests/brs` and the fixtures (including `shared/fixtures/m3u.json`) into
`build/test-root` and runs them. The m3u assertions are the ones Android's `ConformanceTest` makes. Xtream fixtures are
synthetic JSON under `tests/fixtures`.

What this **cannot** verify:

- It is an emulator of the BrightScript runtime, not a Roku. Behavior of `roEVPDigest`, `roRegex`, `LCase` on non-ASCII
  text, `roByteArray.FromAsciiString` with non-ASCII (UTF-8) input and string memory use on real firmware is unverified.
  The fingerprint test only proves ASCII names against the shared fixture.
- Performance and memory. The interpreter timing says nothing about a Roku low-end CPU or its memory limit; measure on a
  device with the Resource Monitor.
- SceneGraph (components, focus, Tasks), the Registry, the HTTP layer and playback: none of it is exercised here.
- `npm test` ignores `bsc` type-checking of the test files (only `source/**` is type-checked by `npm run lint`).

## UI foundation (`components/widgets`, `components/scenes`, `source/ui`, `locale`)

Visual source of truth is Android (`core/designsystem`, DESIGN.md "Midnight & Ivory"); Roku adapts it, never redesigns it.

| Piece | Where | Notes |
| --- | --- | --- |
| Design tokens | `source/ui/UiTokens.brs` | Android colors and sizes (dp x 2 at FHD 1920x1080), safe area 96 x 54 px. `tests/run-ui.mjs` compares them with the Kotlin files. |
| Layout helpers | `source/ui/UiLayout.brs` | Pure functions: button size from text, centering, focus-ring rectangles, horizontal scroll. Tested on the host. |
| `AnaloButton` | `components/widgets` | Focus is a ring plus an inverted fill (never color alone). Grows with its text, so large text does not clip. Variants `primary`, `secondary`, `tab`. |
| `TopBar` | `components/widgets` | Wordmark plus destinations (complete mode). The active destination is bold and underlined. Scrolls horizontally when labels are long. Profile slot is a later task. |
| `WelcomeScreen` | `components/scenes` | Wordmark and tagline as text (the logo raster is a separate task), about 1.8 s, any key except BACK skips it. |
| Strings | `locale/<en_US,es_ES>/translations.ts`, `source/ui/UiLocale.brs` | Keys mirror Android string names. `AnaloUi_tr(key)` (named so because `tr()` is a Roku built-in) loads the table for the device locale on first use. UI strings live only in these files. |

Gotchas found while building this:

- `Label` centers with **`horizAlign`**. `horizontalAlignment` is a `LayoutGroup` field; on a `Label` it is silently ignored, which left the scaffold's wordmark left-aligned. This is a real bug, not a simulator artifact.
- Fonts are declared in each component's XML with the token sizes (`tests/run-ui.mjs` checks they match). Assigning a `Font` node from BrightScript did not render in brs-node.
- Children are initialized before their parent scene, so the string table is loaded lazily by `AnaloUi_tr`, not by `AppScene`.

`tests/run-ui.mjs` runs three checks: pure helpers (no SceneGraph), a SceneGraph smoke test of the components on a staged build, and Node cross-checks (tokens against Android, locale parity with the Android strings, XML rules). None of this proves rendering, focus feel or performance on a real Roku. `brs-node` reports Label heights as 0 for labels with a declared font, so layout is verified by the pure helpers, not by the simulator.
## Deploy script (Windows)

`scripts/deploy.ps1` builds the package, installs it on a Roku in developer mode and launches it.

```powershell
$env:ROKU_IP = "192.168.1.50"          # the Roku's address
$env:ROKU_DEV_PASSWORD = "..."         # optional; asked interactively if missing
./scripts/deploy.ps1                   # add -SkipBuild to reuse build/analo-roku.zip
```

The password is read from the environment or a prompt, and is never stored in the repository. The script uses the
developer web installer (user `rokudev`, digest authentication) and ECP port 8060. It has not yet been run against a
real Roku by the author; report any problem on the first run. The Roku and the computer must be on the same network.

## Adding a test suite

`npm test` runs `tests/run-all.mjs`, which runs every `tests/run-*.mjs` file as one suite. To add a suite, add
`tests/run-<name>.mjs` (and its `.brs` files in `tests/<name>/`); do not edit the `test` script. A suite must exit
non-zero on any failure.

## Home screen (`components/screens/home`, `source/home`)

`HomeScreen` is the hub after the profile is chosen: the `TopBar` (Live TV, Movies, Series are the entry points), a
Continue watching shelf and a Favorites shelf. Android has no separate home (its Movies and Series screens carry the
Continue watching shelf), so the layout is a Roku decision and the rules are Android's.

- **Interface.** In (snapshots): `profile`, `policy`, `catalog` (`[{id, title, kind: live|movie|episode|series, posterUrl, seriesId, durationMs}]`),
  `progress` (store records), `favorites` (ids, newest first). Out (signals): `navigate` (`"live"|"movies"|"series"`),
  `playRequested` (`{item, resumeMs}`; the app decides player or detail from `item.kind`), `removeRequested` (content id; the
  parent persists `hidden = true`, e.g. with `Analo_Home_hideRecord`). `active = true` gives the screen focus. Ports are
  snapshots and signals rather than function-valued fields because a SceneGraph field cannot hold a function.
- **Rules (`source/home/HomeLogic.brs`, pure).** Continue watching = visible by the 15 s rule at the furthest point, not
  hidden, not completed, authorized, most recent `lastPlayedAt` first, dropped when the content is not in the catalog (Android
  `mapNotNull`), one card per series. Favorites = ids that are authorized and in the catalog. Both capped at 20 cards.
  Start screen: Live / Movies / Series, unknown falls back to Live; an Administrator at start-up routes to `"profiles"` (Android
  start-up gate). **Roku addition:** when `available` is given and the chosen section has no content, the router falls through
  Live, Movies, Series. Android opens the chosen section even when empty.
- **Remove from Continue watching** is the remote's `*` (options) key on a card, with a visible hint. Short press, no long press.
- **Low-end tuning.** Few nodes per card, at most 20 cards per shelf, poster `uri` set only for the focused window plus one
  screenful each side and cleared outside it, clipping on shelves, no animation.
- **Strings** reuse Android keys (`movies_continue`, `favorites_title`, `detail_remove_continue`, `nav_live_tv`, `menu_movies`,
  `menu_series`); `home_continue_empty` and `home_favorites_empty` are Roku-only, in the `stream: home` block of the locale files.
- `tests/run-home.mjs`: 68 logic specs (Android-derived cases and `shared/fixtures/progress.json`), a 19-check SceneGraph smoke
  test, and Node checks of the string keys against Android.

Not verified without a device: focus movement and feel, scrolling and clipping (the clipping rect coordinates are an Assumption),
poster loading and memory on low-end Rokus, the `*` key on real remotes, and rendering. Not implemented: Android's "next
unwatched episode after a completed one" series card (needs series detail).

## Application flow (`components/scenes`, `source/app`)

`AppScene` is the integration layer (stream S10). It owns one navigation stack, the profile session, the catalog repository client and every screen. Screens expose plain fields and signals; the scene answers them. A SceneGraph field cannot hold a function, so nothing is wired with function-valued ports (`PlayerController` builds its own Registry ports when none are usable; `LiveScreen` talks to the scene through `urlRequest` / `urlResult` and `favorites` / `favoriteToggleRequested`).

Flow: welcome -> no source (`NoSourceScreen` -> admin gate -> `SettingsScreen` -> `SourceForm`) -> startup profile picker (PIN gate for an Administrator when a PIN is set) -> the profile's start screen -> Live, Movies, Series, detail, player; Home, Settings (administrators) and Profiles are reachable from Home and from the live quick menu.

| Where | BACK does |
| --- | --- |
| Any screen above the root of the stack (Settings, Source form, Movies, Series, Detail, Player, Profile manager, a picker opened from Home) | Pops one screen. The player stops and flushes progress first. |
| Root: Home, the startup profile picker, the no-source screen | Opens the single "Exit ANALO?" dialog (ADR 013 option A). BACK again dismisses it; OK on Exit leaves the app. |
| Live | `LiveScreen` owns BACK: it cancels a number entry, else closes the quick menu, else shows its own single "Exit ANALO?" dialog. The scene never pops Live. |
| PIN pad | Cancels the request; it never unlocks. |
| HOME | Not interceptable (the platform handles it). |

Stack rules (`source/app/AppNav.brs`, tested): pushing a screen already on the stack returns to it and drops what is above; after choosing a profile the stack is `live` (Live start) or `home, movies|series`; a profile switch destroys every screen and the old stack. `*` opens the quick menu in live.

Data: the scene asks `CatalogRepository` (a Task) for category summaries and items, caches them, and applies `Authorization` per profile **before** anything reaches a screen (`source/app/AppFlow.brs`). Loading, error (Android `error_*` keys, Retry), empty and restricted-empty states use `StatusScreen`. Stream URLs are resolved by the repository only after a second authorization check, and never logged or stored in a field other than the player request. Favorites and progress live in the Registry store; `PlayerController` checkpoints progress and resumes through `Analo_Progress_resumeDecision`. Series detail (`get_series_info`) is fetched through `HttpTask` and mapped by `source/app/SeriesDetail.brs`. The language (Settings) is a device preference in the Registry section `analo_ui`.

### Demo build (simulator only)

`npm run build:demo` writes `build/analo-roku-demo.zip`: the normal app plus `bs_const DEMO_MODE=true`, an inline catalog (`demo/components/demo/DemoCatalog`) and synthetic data from `tests/fixtures` served as if by a panel. It seeds a synthetic source unless launched with the argument `nosource`. A host named `fail.analo.invalid` answers 401, to try the error state. Set `ANALO_DEMO_STREAM_URL` at build time to make every stream resolve to a URL you choose; otherwise playback shows the player error screen, which is expected. Run it in BRS Desktop or `node node_modules/brs-node/bin/brs.cli.js build/analo-roku-demo.zip`. The regular `npm run build` has `DEMO_MODE=false`, does not include `demo/`, and `tests/run-app.mjs` checks that the release package carries no demo content. The demo build is never a release.

### Headless app test

`npm test` runs `tests/run-app.mjs`: pure specs for `source/app`, then the demo build is staged and `AppScene` is driven in brs-node with scripted key events (`injectKey`, for screens that expose `handleKey`; other keys bubble to the host as on a device) and control activations (`button.activated`, `grid.itemSelected`, for controls brs-node cannot focus), asserting the screen sequence for a first run, a profile session, movie and series playback requests, favorites, language, a restricted profile, a failing source, a PIN-gated profile, source removal and the exit dialog. It proves navigation and data flow on the interpreter, not rendering, focus, Tasks or playback on a Roku.
