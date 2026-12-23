# ANALO for Roku (scaffold)

Planning only: see [docs/ROKU.md](../../docs/ROKU.md). This folder holds a compilable skeleton; the product screens arrive
phase by phase. Roku never claims a feature before Android has shipped it.

## Build

Requires Node.js 20 or newer.

```sh
cd apps/roku
npm ci
npm run lint     # type-check without producing a package
npm run build    # writes build/analo-roku.zip
```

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
npm test        # runs tests/brs/*.brs in the brs-node interpreter (BrightScript Simulation Engine), Node 20+
```

`tests/run.mjs` stages `source/providers`, `tests/brs` and the fixtures (including `shared/fixtures/m3u.json`) into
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
