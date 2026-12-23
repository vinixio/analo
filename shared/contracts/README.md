# Shared contracts

The portable contracts of ANALO are **reverse-documented from the Android implementation** in
[docs/MULTIPLATFORM.md](../../docs/MULTIPLATFORM.md) section 4. They describe what Android does today; a change to
one is an ADR for the owner, never a silent edit.

This folder is the pointer for conformance work:

- The behavior is specified by the prose in section 4 and proved by the synthetic fixtures in
  [`../fixtures`](../fixtures). Every platform's tests read the **same files**.
- Android runs them in `core/providers/src/test/.../conformance/ConformanceTest.kt`. Roku runs them with its own
  BrightScript tests once `apps/roku` exists.

## Fixture format

Each file is UTF-8 JSON with `contract` (name), `version` (integer, bumped when the format or expectation changes)
and a `description`. Fixtures contain only synthetic data: no real credentials, URLs, provider data or artwork.

| File | Contract | Shape |
| --- | --- | --- |
| `authorization.json` | Default-deny authorization | `catalog` (categories and channels) and `cases`: `role`, `allowed`, `denied`, expected `visible` map of category id to channel ids, optional `notVisible` ids |
| `progress.json` | Progress thresholds, completion, Continue Watching, resume | `constants`, then `isComplete`, `continueWatching` and `resume` case lists |
| `m3u.json` | M3U parsing and stable identity | `playlist` lines, expected categories with channels as `[id, number, name, epgId, logo]`, and a rotation check that proves ids do not depend on the stream URL |

## Adding a fixture

1. Add the JSON file and describe it here.
2. Add an Android test that reads it. Run `./gradlew :core:providers:test`.
3. A fixture that Android fails is a bug in the fixture or in the contract: report it, do not work around it.
