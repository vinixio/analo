// Host-side BrightScript test runner. Runs the domain and player sources plus the specs in tests/ on the brs-node
// interpreter (a community BrightScript simulator), then fails the process if any spec failed.
// Proves the pure player logic only. The SceneGraph Video node and PlayerController cannot run here.
import { spawnSync } from "node:child_process";
import { readdirSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const require = createRequire(import.meta.url);
const cli = require.resolve("brs-node/bin/brs.cli.js");
const verbose = process.argv.includes("--verbose");

const brs = (dir) =>
  readdirSync(join(root, dir))
    .filter((f) => f.endsWith(".brs"))
    .sort()
    .map((f) => join(root, dir, f));
// source/main.brs is not loaded: the test Main() replaces it.
const files = [...brs("source/domain"), ...brs("source/player"), ...brs("tests/player")];

const run = spawnSync(process.execPath, [cli, "--no-sg", "--colors", "0", ...files], {
  cwd: root,
  encoding: "utf8",
  maxBuffer: 64 * 1024 * 1024,
});
const out = `${run.stdout ?? ""}\n${run.stderr ?? ""}`;
const lines = out.split(/\r?\n/);
const result = lines.find((l) => l.startsWith("RESULT "));

// The interpreter prints a network-gateway warning on some platforms; ignore it.
const shown = lines.filter((l) =>
  verbose ? l.trim() !== "" : /^(FAIL|INFO|RESULT) /.test(l),
);
console.log(shown.join("\n"));

if (!result) {
  console.error("\nNo RESULT line: the specs did not finish. Full interpreter output:\n");
  console.error(out);
  process.exit(1);
}
const failed = Number(/failed=(\d+)/.exec(result)?.[1] ?? "1");
process.exit(failed === 0 ? 0 : 1);
