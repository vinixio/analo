// Host-side runner for the analog live logic (stream S6). brs-node, no SceneGraph. Proves the pure logic only: key
// mapping, navigation, number entry and the BACK rule. Components under components/screens/live run in the UI smoke
// of this suite when brs-node allows (see run-live-smoke below); none of it proves behavior on a real Roku.
import { spawnSync } from "node:child_process";
import { cpSync, readdirSync, rmSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const require = createRequire(import.meta.url);
const cli = require.resolve("brs-node/bin/brs.cli.js");
const verbose = process.argv.includes("--verbose");
const brs = (dir) => readdirSync(join(root, dir)).filter((f) => f.endsWith(".brs")).sort().map((f) => join(root, dir, f));
const files = [...brs("source/analog"), ...brs("tests/live").filter((f) => !f.endsWith("Smoke.brs"))];

const run = spawnSync(process.execPath, [cli, "--no-sg", "--colors", "0", ...files], { cwd: root, encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
const out = `${run.stdout ?? ""}\n${run.stderr ?? ""}`;
const lines = out.split(/\r?\n/);
const result = lines.find((l) => l.startsWith("RESULT "));
console.log(lines.filter((l) => (verbose ? l.trim() !== "" : /^(FAIL|INFO|RESULT) /.test(l))).join("\n"));
let failed = 0;
if (!result) {
  console.error("\nNo RESULT line: the specs did not finish. Full interpreter output:\n");
  console.error(out);
  process.exit(1);
}
failed += Number(/failed=(\d+)/.exec(result)?.[1] ?? "1");

// SceneGraph smoke on the staged bsc output (components need the staged build). Proves load, contract and key
// handling in brs-node only.
const bsc = require.resolve("brighterscript/dist/cli.js");
const staging = join(root, "build", "live-staging");
rmSync(staging, { recursive: true, force: true });
const built = spawnSync(process.execPath, [bsc, "--project", "bsconfig.json", "--createPackage", "false", "--stagingDir", staging], { cwd: root, encoding: "utf8" });
if (built.status !== 0) {
  console.log(`FAIL bsc failed: ${built.stdout}${built.stderr}`);
  failed++;
} else {
  rmSync(join(staging, "source", "main.brs"));
  cpSync(join(root, "tests", "live", "Framework.brs"), join(staging, "source", "LiveTestFramework.brs"));
  cpSync(join(root, "tests", "live", "Smoke.brs"), join(staging, "source", "LiveTestSmoke.brs"));
  const staged = ["analog", "ui"].flatMap((d) => readdirSync(join(staging, "source", d)).filter((f) => f.endsWith(".brs")).map((f) => `source/${d}/${f}`));
  const sg = spawnSync(process.execPath, [cli, "--colors", "0", "--root", staging, ...staged, "source/LiveTestFramework.brs", "source/LiveTestSmoke.brs"], { cwd: staging, encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
  const sgOut = `${sg.stdout ?? ""}\n${sg.stderr ?? ""}`;
  const sgLines = sgOut.split(/\r?\n/);
  console.log(sgLines.filter((l) => (verbose ? l.trim() !== "" : /^(FAIL|INFO) /.test(l))).join("\n"));
  const sgResult = sgLines.find((l) => l.startsWith("RESULT "));
  if (!sgResult) {
    console.log("FAIL smoke: no RESULT line; the specs did not finish. Interpreter output follows.");
    console.log(sgOut);
    failed++;
  } else {
    console.log(`smoke: ${sgResult}`);
    failed += Number(/failed=(\d+)/.exec(sgResult)?.[1] ?? "1");
  }
}
console.log(`RESULT live failed=${failed}`);
process.exit(failed === 0 ? 0 : 1);
