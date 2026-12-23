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

`npm test` runs `tests/run.mjs`, which loads the domain and `tests/*.brs` into the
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
