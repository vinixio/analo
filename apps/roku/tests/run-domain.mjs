// Host-side runner: executes the BrightScript domain and its tests in the brs-node interpreter.
// Usage: node tests/run.mjs        (npm test)
import { createRequire } from "node:module";
import { readdirSync } from "node:fs";
import { dirname, join, relative, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { Writable } from "node:stream";

const require = createRequire(import.meta.url);
const brs = require("brs-node");

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const fixtures = resolve(root, "..", "..", "shared", "fixtures");

const brsFiles = (dir) =>
  readdirSync(dir)
    .filter((f) => f.endsWith(".brs"))
    .sort()
    .map((f) => relative(root, join(dir, f)));

const files = [...brsFiles(join(root, "source", "domain")), ...brsFiles(join(root, "tests"))];

let output = "";
const sink = new Writable({
  write(chunk, _enc, done) {
    output += chunk.toString();
    done();
  },
});

const payload = await brs.createPayloadFromFiles(files, undefined, undefined, root, fixtures);
const result = await brs.executeFile(payload, { stdout: sink, stderr: sink, post: false, root, ext: fixtures });

const lines = output.split(/\r?\n/);
const fails = lines.filter((l) => l.startsWith("FAIL "));
const pass = lines.filter((l) => l.startsWith("PASS ")).length;
const summary = lines.find((l) => l.startsWith("RESULT "));

for (const l of fails) console.error(l);
const other = lines.filter((l) => l.trim() && !/^(PASS|FAIL|RESULT) /.test(l));
if (other.length) console.error(other.join("\n"));

const match = summary && /^RESULT passed=(\d+) failed=(\d+)$/.exec(summary.trim());
if (!match) {
  console.error(`No RESULT line: the BrightScript run did not finish (exit reason ${result?.exitReason}).`);
  process.exit(1);
}
const [passed, failed] = [Number(match[1]), Number(match[2])];
console.log(`BrightScript domain tests: ${passed} passed, ${failed} failed (${pass} PASS lines)`);
if (failed > 0 || fails.length > 0 || passed === 0 || passed !== pass) process.exit(1);
