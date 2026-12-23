// Host-side BrightScript test runner. Stages source/providers, the test files and the fixtures into
// build/test-root and runs them in the brs-node interpreter (BrightScript Simulation Engine, no device needed).
// Exit code 0 only when the interpreter reports at least one passed assertion and no failures.
import { spawnSync } from "node:child_process";
import { cpSync, mkdirSync, readdirSync, rmSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const app = resolve(here, "..");
const root = join(app, "build", "test-root");
const cli = join(app, "node_modules", "brs-node", "bin", "brs.cli.js");

rmSync(root, { recursive: true, force: true });
mkdirSync(join(root, "tests"), { recursive: true });
mkdirSync(join(root, "shared"), { recursive: true });
cpSync(join(app, "tests", "fixtures"), join(root, "tests", "fixtures"), { recursive: true });
cpSync(resolve(app, "..", "..", "shared", "fixtures", "m3u.json"), join(root, "shared", "m3u.json"));

// brs-node loads every file under <root>/source when no file is listed; basenames must be unique.
mkdirSync(join(root, "source"), { recursive: true });
for (const dir of [join(app, "source", "providers"), join(app, "tests", "brs")]) {
  for (const f of readdirSync(dir).filter((n) => n.endsWith(".brs"))) cpSync(join(dir, f), join(root, "source", f));
}

const run = spawnSync(process.execPath, [cli, "--no-sg", "--root", root], { encoding: "utf8", timeout: 300000 });
const out = `${run.stdout ?? ""}${run.stderr ?? ""}`;
// The CLI probes the network gateway at startup; that noise is irrelevant here.
const shown = out.split(/\r?\n/).filter((l) => l.startsWith("ANALO_TEST_") || /error|syntax|runtime/i.test(l) && !/wmic|Gateway/i.test(l));
console.log(shown.join("\n"));

const match = out.match(/ANALO_TEST_RESULT passed=(\d+) failed=(\d+)/);
if (!match) {
  console.error("Test run did not report a result. Raw output follows.\n" + out);
  process.exit(1);
}
const [passed, failed] = [Number(match[1]), Number(match[2])];
console.log(`BrightScript tests: ${passed} passed, ${failed} failed`);
process.exit(failed === 0 && passed > 0 ? 0 : 1);
