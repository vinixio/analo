// Host-side VOD runner (brs-node). Proves logic and component wiring under an interpreter; proves nothing about a real
// Roku (focus speed, memory, grid performance, real image loading, layout).
//   1. pure helpers (source/vod) without SceneGraph, using the Android-derived specs in tests/vod/Specs.brs;
//   2. a SceneGraph smoke test of components/screens/vod on the staged build;
//   3. Node checks: the vod locale block exists in both languages, every key used by the VOD sources is defined.
import { spawnSync } from "node:child_process";
import { cpSync, mkdirSync, readFileSync, readdirSync, rmSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const require = createRequire(import.meta.url);
const cli = require.resolve("brs-node/bin/brs.cli.js");
const bsc = require.resolve("brighterscript/dist/cli.js");
const verbose = process.argv.includes("--verbose");

let failed = 0;
const fail = (msg) => {
  failed++;
  console.log(`FAIL node :: ${msg}`);
};
const check = (cond, msg) => (cond ? console.log(`PASS node :: ${msg}`) : fail(msg));
const brsFiles = (dir) =>
  readdirSync(join(root, dir))
    .filter((f) => f.endsWith(".brs"))
    .sort()
    .map((f) => `${dir}/${f}`);
const walk = (dir, ext) =>
  readdirSync(dir, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? walk(join(dir, e.name), ext) : e.name.endsWith(ext) ? [join(dir, e.name)] : []));

function runBrs(label, args, cwd) {
  const run = spawnSync(process.execPath, [cli, "--colors", "0", ...args], { cwd, encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
  const out = `${run.stdout ?? ""}\n${run.stderr ?? ""}`;
  const lines = out.split(/\r?\n/);
  const shown = lines.filter((l) => (verbose ? l.trim() !== "" : /^(FAIL|INFO) /.test(l)));
  if (shown.length) console.log(shown.join("\n"));
  const result = lines.find((l) => l.startsWith("RESULT "));
  if (!result) {
    fail(`${label}: no RESULT line; the specs did not finish. Interpreter output follows.`);
    console.error(out);
    return;
  }
  console.log(`${label}: ${result}`);
  const n = Number(/failed=(\d+)/.exec(result)?.[1] ?? "1");
  const passed = Number(/passed=(\d+)/.exec(result)?.[1] ?? "0");
  if (passed === 0) fail(`${label}: zero specs ran`);
  failed += n;
}

// 1. Pure logic.
runBrs("logic", ["--no-sg", "--root", root, "source/domain/types.brs", "source/domain/progress.brs", ...brsFiles("source/vod"), "tests/vod/Framework.brs", "tests/vod/Specs.brs"], root);

// 2. SceneGraph smoke on the staged build.
const staging = join(root, "build", "vod-staging");
rmSync(staging, { recursive: true, force: true });
const built = spawnSync(process.execPath, [bsc, "--project", "bsconfig.json", "--createPackage", "false", "--stagingDir", staging], { cwd: root, encoding: "utf8" });
if (built.status !== 0) {
  fail(`bsc failed: ${built.stdout}${built.stderr}`);
} else {
  rmSync(join(staging, "source", "main.brs"));
  mkdirSync(join(staging, "tests"), { recursive: true });
  cpSync(join(root, "tests", "vod", "Framework.brs"), join(staging, "source", "VodTestFramework.brs"));
  cpSync(join(root, "tests", "vod", "Smoke.brs"), join(staging, "source", "VodTestSmoke.brs"));
  const sub = (d) => readdirSync(join(staging, "source", d)).filter((f) => f.endsWith(".brs")).map((f) => `source/${d}/${f}`);
  runBrs("smoke", ["--root", staging, ...sub("domain"), ...sub("ui"), ...sub("vod"), "source/VodTestFramework.brs", "source/VodTestSmoke.brs"], staging);
}

// 3. Locale block and key use.
const readTs = (loc) => readFileSync(join(root, "locale", loc, "translations.ts"), "utf8");
for (const loc of ["en_US", "es_ES"]) {
  const ts = readTs(loc);
  check(ts.includes("<!-- stream: vod (begin) -->") && ts.includes("<!-- stream: vod (end) -->"), `${loc} has the stream: vod block`);
}
const defined = new Set([...readTs("en_US").matchAll(/<source>([^<]*)<\/source>/g)].map((m) => m[1]));
const used = new Set();
for (const f of [...walk(join(root, "components", "screens", "vod"), ".brs"), ...walk(join(root, "source", "vod"), ".brs")]) {
  const src = readFileSync(f, "utf8");
  for (const [, k] of src.matchAll(/AnaloUi_tr\("([^"]+)"\)/g)) used.add(k);
  // Keys returned by the pure logic as labelKey / progressKey and translated by the screens.
  for (const [, k] of src.matchAll(/(?:labelKey|startOverKey|progressKey)[:=]\s*"([a-z_]+)"/g)) used.add(k);
}
check(used.size > 10, `found ${used.size} VOD string keys`);
for (const k of used) check(defined.has(k), `string key defined: ${k}`);

console.log(`RESULT vod failed=${failed}`);
process.exit(failed === 0 ? 0 : 1);
