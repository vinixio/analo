# Catalog and networking (stream S2b)

Plain BrightScript, no SceneGraph, port-driven so a Task can run it and the host tests can drive it with a fake HTTP
port. The SceneGraph wrappers are `components/net/HttpTask.*` and `components/net/CatalogRepository.*`.

| File | What it does |
| --- | --- |
| `CatalogConfig.brs` | Every limit as a configurable constant (concurrency 2, timeouts, size caps, TTL, chunk size, memory overhead guesses). Starting values, not measurements. |
| `HttpCore.brs` | The HTTP port contract, status to error-code enum (`Http_codes`) with locale keys, URL redaction, `Http_fetchSync`, JSON reading, and the device port over `roUrlTransfer` (CA bundle, peer and host verification, gzip, stall detection, size cap, cancellation). |
| `FileLines.brs` | Reads a large file in line-aligned chunks (a multi-byte character is never split) and feeds a sink; used for the M3U parser and for snapshots. |
| `CatalogLayout.brs` | Port of `core/domain` `CatalogLayout` (apply, edit, numbers) and of `SyncCodec.decodeLayout` (strict decode). |
| `CatalogSnapshot.brs` | Compact tab-separated snapshot on `cachefs:/`, one file per section. No credentials, no URLs. |
| `CatalogCore.brs`, `CatalogReads.brs` | The catalog state machine: Xtream per-category loading with at most two requests in flight, on-demand priority, ingest filter, stale snapshots, M3U download and incremental parse, stream URL resolution, memory estimate. |

## Memory discipline

* Items are stored once, in the category records, as compact records (`id, number, name, epgId, logo`).
* Hidden categories are dropped before storing (the layout ingest filter is passed to `XtreamMapper` and `M3uParser`)
  and are never requested from the panel.
* The layout view (`items()`, `view()`) returns arrays of references to the same records; only a channel whose number
  is overridden is copied.
* Live Xtream stream URLs are not stored; they are rebuilt from the id (`resolveUrl`). Only movie locators (they need the
  container extension) and M3U locators live in one shared map.
* Large bodies go to a file in `tmp:/` and are read back in chunks; the file is deleted after use.
* `memory()` reports an **estimate** (string lengths plus a configurable per-record overhead). The overhead is a guess
  until the Phase 0 spike measures it with the Resource Monitor.

## Not verified without a device

`roUrlTransfer` behavior (TLS verification against `common:/certs/ca-bundle.crt`, redirects, gzip, the stall detector),
real download and `ParseJson` speed, real memory, `roByteArray.ToAsciiString` with non-ASCII bytes, `cachefs:/`
persistence across channel launches, whether the target panels honor `category_id` (a panel that ignores it is detected and
handled, but that path is also only exercised against the fake), and everything about the two SceneGraph Tasks. The host
tests prove the logic through a fake port under the `brs-node` interpreter, whose timings say nothing about a Roku.
