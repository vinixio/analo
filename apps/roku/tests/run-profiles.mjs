// Host-side runner for stream S7a (profiles, PIN). brs-node, no device. Loads source/domain, source/store,
// source/profiles, the store test framework and fake registry, and tests/profiles. Also cross-checks the PBKDF2
// output against Node's crypto.pbkdf2Sync. A green run does not prove behavior on a real Roku.
import { spawnSync } from "node:child_process";
import { pbkdf2Sync } from "node:crypto";
import { cpSync, mkdirSync, readdirSync, rmSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const fixtures = resolve(root, "..", "..", "shared", "fixtures");
const require = createRequire(import.meta.url);
const cli = require.resolve("brs-node/bin/brs.cli.js");
const brs = (dir, skip = []) =>
  readdirSync(join(root, dir)).filter((f) => f.endsWith(".brs") && !skip.includes(f)).sort().map((f) => join(root, dir, f));
const files = [
  ...brs("source/domain"),
  ...brs("source/store"),
  ...brs("source/profiles"),
  join(root, "tests/store/Framework.brs"),
  join(root, "tests/store/FakeRegistry.brs"),
  ...brs("tests/profiles"),
];
const run = spawnSync(process.execPath, [cli, "--no-sg", "--colors", "0", "--ext-vol", fixtures, ...files], {
  cwd: root, encoding: "utf8", maxBuffer: 64 * 1024 * 1024,
});
const lines = `${run.stdout ?? ""}\n${run.stderr ?? ""}`.split(/\r?\n/);
let failed = 0;
for (const l of lines) if (l.startsWith("FAIL ")) { console.log(l); failed++; }
const result = lines.find((l) => l.startsWith("RESULT "));
if (!result) {
  console.error("No RESULT line: the specs did not finish.\n" + lines.join("\n"));
  process.exit(1);
}
const m = /passed=(\d+) failed=(\d+)/.exec(result);
const passed = Number(m[1]);
failed = Math.max(failed, Number(m[2]));
let vectors = 0;
for (const l of lines) {
  const v = /^PBKDF2 (\S+) (\S+) (\d+) (\S+)$/.exec(l);
  if (!v) continue;
  vectors++;
  const want = pbkdf2Sync(v[1], Buffer.from(v[2], "hex"), Number(v[3]), 32, "sha256").toString("hex");
  if (want !== v[4]) { console.log(`FAIL pbkdf2 :: ${v[3]} iterations differ from node crypto`); failed++; }
}

// SceneGraph smoke on the staged build (components need the bsc output). Structure only.
const staging = join(root, "build", "profiles-staging");
rmSync(staging, { recursive: true, force: true });
const bsc = require.resolve("brighterscript/dist/cli.js");
const built = spawnSync(process.execPath, [bsc, "--project", "bsconfig.json", "--createPackage", "false", "--stagingDir", staging], { cwd: root, encoding: "utf8" });
let smokePassed = 0;
if (built.status !== 0) {
  console.log("FAIL smoke :: bsc failed: " + built.stdout + built.stderr);
  failed++;
} else {
  rmSync(join(staging, "source", "main.brs"));
  cpSync(join(root, "tests", "profiles", "sg", "Smoke.brs"), join(staging, "source", "ProfilesSmoke.brs"));
  const stagedFiles = (d) => readdirSync(join(staging, d)).filter((f) => f.endsWith(".brs")).map((f) => d + "/" + f);
  const sg = spawnSync(process.execPath, [cli, "--colors", "0", "--root", staging, ...stagedFiles("source/ui"), ...stagedFiles("source/domain"), ...stagedFiles("source/profiles"), "source/ProfilesSmoke.brs"], { cwd: staging, encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
  const sl = `${sg.stdout ?? ""}\n${sg.stderr ?? ""}`.split(/\r?\n/);
  for (const l of sl) if (l.startsWith("FAIL ")) { console.log(l); failed++; }
  const r = sl.find((l) => l.startsWith("RESULT "));
  if (!r) { console.log("FAIL smoke :: no RESULT line\n" + sl.join("\n")); failed++; }
  else smokePassed = Number(/passed=(\d+)/.exec(r)[1]);
}
if (vectors < 2) { console.log("FAIL pbkdf2 :: vectors missing"); failed++; }
console.log(`profiles: ${passed} passed, smoke ${smokePassed} passed, ${failed} failed, ${vectors} PBKDF2 vectors checked against node crypto`);
process.exit(failed === 0 && passed > 0 ? 0 : 1);
