# ANALO Roku Phase 0 spike (throwaway diagnostic channel)

This is **not** product code and not the ANALO app. It is one sideloadable channel with a menu of on-demand checks, so
the owner can answer the open platform questions in [docs/ROKU.md](../../docs/ROKU.md) on a real Roku with a single
install. **Nothing here has been run on a real Roku yet**; it only type-checks and packages in CI. Expect to fix small
BrightScript mistakes on the first device run, and treat any result as unverified until the check ran on your device.

Each check prints PASS, FAIL or INFO with numbers on screen and the same lines to the debug console (port 8085:
`telnet <roku-ip> 8085`). The **Results** item lists every check's last result so you can screenshot or read it.

## Privacy

URLs typed in the spike (HTTPS URL, text URL, stream URL) live in memory only. They are never written to the registry
or a file, never printed to the console, and are scrubbed from error text on screen. Reports show only the host name
of the HTTPS and download checks. Device and user identifiers are not read. Use your own authorized sources.

## Build and install

Requires Node.js 22 or newer.

```sh
cd apps/roku-spike
npm ci
npm run lint
npm run build          # build/analo-roku-spike.zip
```

Install with developer mode on (see [apps/roku/README.md](../roku/README.md) for enabling it), either:

- the web installer at `http://<roku-ip>` (choose the zip, Install), or
- the script (the same approach as `apps/roku/scripts/deploy.ps1`, with a parametrized package path):

```powershell
$env:ROKU_IP = "192.168.1.50"
./scripts/deploy.ps1                                   # builds and installs build/analo-roku-spike.zip
./scripts/deploy.ps1 -SkipBuild -PackagePath C:\path\to\other.zip
```

The developer password is read from `ROKU_DEV_PASSWORD` or a prompt, never stored. Installing the spike replaces the
sideloaded dev channel (a Roku holds one), so reinstall `apps/roku` afterwards.

## Checks

| Menu item | What it does |
| --- | --- |
| 1. Registry | Writes growing 1 KB blobs until Write or Flush fails (cap 256 KB), once with barely compressible and once with highly compressible data; reports flushed bytes, free space before/after, `'.'` in section names, Flush timing in ms |
| 2. Hashing speed | Reports which of roHMAC, roEVPDigest, roEVPCipher, roEVPKDF exist; checks SHA-256 and PBKDF2 test vectors; times 1, 1000 and 10000 chained HMAC-SHA256 iterations and extrapolates to 150,000 |
| 3a/3b. HTTPS GET | Editable URL (default: a Google endpoint, expected to answer an HTTP error status over valid TLS). Uses `common:/certs/ca-bundle.crt`; reports TLS result, status, time. Runs in a Task |
| 3c/3d. Download | Editable URL for a text list (about 13,000 lines); downloads, parses incrementally into compact records, reports time and memory via roAppMemoryMonitor when available |
| 4. Key events | Lists every key event with its code name, DOWN/UP times, and whether repeated press events arrive while held (long-press by timing). Press BACK three times to leave |
| 5. Playback tester | Editable stream URL, format selector (auto, hls, dash, mp4, ts), plays through a Video node; shows state, errorCode, errorMsg, errorStr, formats and the raw fields of availableAudioTracks and availableSubtitleTracks. BACK stops |
| 6. Device info | Model, firmware, display, connection, decode support for common codecs, memory limits |
| Results | Every check's last result in one scrollable list |

## Which assumption each check resolves

| Check | ROKU.md item it answers |
| --- | --- |
| 1. Registry | "Registry" row of the technology stack (real capacity, whether compression helps in practice); registry budget for progress, tokens and PIN state; whether `'.'` is safe in section names; cost of the Flush the 5-second checkpoint depends on |
| 2. Hashing | Administrator PIN section: whether PBKDF2 or HMAC-SHA256 is available and how many iterations fit in about a second on this device |
| 3a. HTTPS | Sync risks: "TLS" (does the CA bundle cover Google's chain) and the "Threading" assumption (roUrlTransfer inside a Task) |
| 3c. Download | Catalog volume and memory limits proposal (incremental parse, compact records) and the "Numeric limit depends on the model" memory statement |
| 4. Keys | Input section: long-press detection (not confirmed), the options key `*`, replay as an ordinary key event, BACK delivery; HOME never arrives (confirms it is system-owned) |
| 5. Playback | Unconfirmed formats (raw MPEG-TS over HTTP, other codecs) and the exact audio/subtitle track fields of the Video node; header and user-agent limits show up as errors |
| 6. Device | Memory limits, resolution list, and which codecs this model decodes, for the low-end device test |

Record the outcomes in ROKU.md by hand after running; this folder never edits docs.
