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

## Tests

```sh
cd apps/roku
npm test
```

`npm test` runs the BrightScript specs in `tests/` on the host with [brs-node](https://github.com/lvcabral/brs-engine)
(a community BrightScript interpreter), through `tests/run.mjs`. It prints `FAIL` lines, `INFO` lines (measurements) and a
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
