# Shared contracts

The portable contracts of ANALO are **reverse-documented from the Android implementation** in
[docs/MULTIPLATFORM.md](../../docs/MULTIPLATFORM.md) section 4. They describe what Android does today; a change to
one is an ADR for the owner, never a silent edit.

This folder is the pointer for conformance work:

- The behavior is specified by the prose in section 4 and proved by the synthetic fixtures in
  [`../fixtures`](../fixtures). Every platform's tests read the **same files**.
- Android runs them in `core/providers/src/test/.../conformance/ConformanceTest.kt` (authorization, progress, M3U) and `DomainConformanceTest.kt` (attempt limiter, favorites, profile rules). Roku runs them with its own
  BrightScript tests once `apps/roku` exists.

## Fixture format

Each file is UTF-8 JSON with `contract` (name), `version` (integer, bumped when the format or expectation changes)
and a `description`. Fixtures contain only synthetic data: no real credentials, URLs, provider data or artwork.

| File | Contract | Shape |
| --- | --- | --- |
| `authorization.json` | Default-deny authorization | `catalog` (categories and channels) and `cases`: `role`, `allowed`, `denied`, expected `visible` map of category id to channel ids, optional `notVisible` ids |
| `progress.json` | Progress thresholds, completion, Continue Watching, resume | `constants`, then `isComplete`, `continueWatching` and `resume` case lists |
| `attempt-limiter.json` | PIN attempt limiting | `constants`, `pin`, `wrongPin`, and `cases`: ordered `steps` of `atMs` (time is a parameter), `pin` tried, and `expect` (`result` Wrong/Locked/Success, `attemptsBeforeLock` or `remainingMs`, resulting `failures` and `lockedUntilMs`). 5 free attempts, then 30 s doubling to a 15 min cap; a locked attempt is refused and not counted; success resets |
| `favorites.json` | Favorites | `toggle` (start list, toggles, expected newest-first list), `cap` (500 max, oldest dropped) and `select` (favorites that are candidates and authorized, newest first, deduplicated; default-deny for Child and Guest). Per-profile isolation belongs to the store, not to these pure functions |
| `profile-rules.json` | Profile invariants | `constants`, `normalizeName`, `normalizeAvatar`, `canCreate` (max 8, unique ignoring case) and `canDelete` (the last Administrator is never deleted). Profiles are `[name, role]` pairs |
| `m3u.json` | M3U parsing and stable identity | `playlist` lines, expected categories with channels as `[id, number, name, epgId, logo]`, and a rotation check that proves ids do not depend on the stream URL |

## Adding a fixture

1. Add the JSON file and describe it here.
2. Add an Android test that reads it. Run `./gradlew :core:providers:test`.
3. A fixture that Android fails is a bug in the fixture or in the contract: report it, do not work around it.

## Generated assets

`shared/design-tokens/tokens.json` and `shared/localization/{en,es}.json` are **generated** from the Android sources by `node tools/export-shared.mjs` (Node 22, no dependencies): colors, typography and the glass panel from `core/designsystem`, and a fixed list of strings from `apps/android/src/main/res/values{,-es}/strings.xml` (welcome, navigation, profiles, PIN, source entry, no source, errors, favorites). Android owns the values; never edit these files by hand. `node tools/export-shared.mjs --check` fails when they differ from the sources, and the `Shared assets drift check` workflow runs it. To expose another string, add its name to `STRING_NAMES` in the script. Android has no spacing tokens, so none are exported. Strings keep Android format arguments (`%1$s`, `%1$d`); plurals are exported as `{ one, other }` objects.
