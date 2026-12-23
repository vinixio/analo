// Runs every host-side suite: each tests/run-*.mjs file is one suite. Adding a suite needs no change to package.json.
import { readdirSync } from "node:fs";
import { spawnSync } from "node:child_process";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const suites = readdirSync(here).filter((f) => /^run-(?!all).*\.mjs$/.test(f)).sort();
if (suites.length === 0) {
  console.error("No suites found.");
  process.exit(1);
}
const failed = [];
for (const suite of suites) {
  console.log(`\n=== ${suite} ===`);
  const r = spawnSync(process.execPath, [join(here, suite)], { stdio: "inherit" });
  if (r.status !== 0) failed.push(suite);
}
console.log(failed.length ? `\nFAILED suites: ${failed.join(", ")}` : `\nAll ${suites.length} suites passed.`);
process.exit(failed.length ? 1 : 0);
