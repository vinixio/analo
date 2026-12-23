// Host-side runner for the home stream (brs-node). Two checks, neither proves behavior on a real Roku:
//   1. pure logic (source/home + source/domain) without SceneGraph, with shared/fixtures/progress.json as ext1:
//   2. a SceneGraph smoke test of HomeScreen on the staged build (components need the bsc output)
// Plus Node cross-checks: the tr() keys the home components use exist, and Android strings agree.
import { spawnSync } from "node:child_process";
import { readFileSync, readdirSync, cpSync, mkdirSync, rmSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join, relative, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const fixtures = resolve(root, "..", "..", "shared", "fixtures");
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

const brsIn = (dir) =>
  readdirSync(join(root, dir))
    .filter((f) => f.endsWith(".brs"))
    .sort()
    .map((f) => `${dir}/${f}`);

function runBrs(label, args, cwd) {
  const run = spawnSync(process.execPath, [cli, "--colors", "0", ...args], { cwd, encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
  const out = `${run.stdout ?? ""}\n${run.stderr ?? ""}`;
  const lines = out.split(/\r?\n/);
  const shown = lines.filter((l) => (verbose ? l.trim() !== "" : /^(FAIL|INFO) /.test(l)));
  if (shown.length) console.log(shown.join("\n"));
  const result = lines.find((l) => l.startsWith("RESULT "));
  if (!result) {
    fail(`${label}: no RESULT line, the specs did not finish`);
    console.error(out);
    return;
  }
  const passed = Number(/passed=(\d+)/.exec(result)?.[1] ?? "0");
  const bad = Number(/failed=(\d+)/.exec(result)?.[1] ?? "1");
  console.log(`${label}: ${result}`);
  if (bad !== 0 || passed === 0) failed += bad || 1;
}

// 1. Pure logic.
runBrs(
  "home logic",
  ["--no-sg", "--root", root, "--ext-vol", fixtures, ...brsIn("source/domain"), ...brsIn("source/home"), "tests/home/Framework.brs", "tests/home/Specs.brs", "tests/home/Main.brs"],
  root,
);

// 2. SceneGraph smoke on the staged build.
const staging = join(root, "build", "home-staging");
rmSync(staging, { recursive: true, force: true });
const built = spawnSync(process.execPath, [bsc, "--project", "bsconfig.json", "--createPackage", "false", "--stagingDir", staging], { cwd: root, encoding: "utf8" });
if (built.status !== 0) {
  fail(`bsc failed: ${built.stdout}${built.stderr}`);
} else {
  rmSync(join(staging, "source", "main.brs"));
  cpSync(join(root, "tests", "home", "Framework.brs"), join(staging, "source", "HomeTestFramework.brs"));
  cpSync(join(root, "tests", "home", "Smoke.brs"), join(staging, "source", "HomeTestSmoke.brs"));
  const stagedUi = readdirSync(join(staging, "source", "ui")).map((f) => `source/ui/${f}`);
  runBrs("home smoke", [...stagedUi, "source/HomeTestFramework.brs", "source/HomeTestSmoke.brs", "--root", staging], staging);
}

// 3. Cross-file checks.
const walk = (dir, ext) => readdirSync(dir, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? walk(join(dir, e.name), ext) : e.name.endsWith(ext) ? [join(dir, e.name)] : []));
const readTs = (loc) =>
  Object.fromEntries([...readFileSync(join(root, "locale", loc, "translations.ts"), "utf8").matchAll(/<source>([^<]*)<\/source>\s*<translation>([^<]*)<\/translation>/g)].map((m) => [m[1], m[2]]));
const en = readTs("en_US");
const es = readTs("es_ES");
const files = [...walk(join(root, "components", "screens", "home"), ".brs"), join(root, "source", "home", "HomeLogic.brs")];
const keys = new Set();
for (const f of files) {
  const text = readFileSync(f, "utf8");
  for (const [, key] of text.matchAll(/AnaloUi_tr\("([^"]+)"\)/g)) keys.add(key);
  for (const [, key] of text.matchAll(/(?:titleKey|emptyKey|textKey): "([^"]+)"/g)) keys.add(key);
}
check(keys.size >= 6, `found ${keys.size} home string keys`);
for (const key of keys) check(key in en && key in es, `home key ${key} exists in en_US and es_ES`);
const android = (p) =>
  Object.fromEntries([...readFileSync(join(root, "..", "..", "apps", "android", "src", "main", "res", p, "strings.xml"), "utf8").matchAll(/<string name="([a-z0-9_]+)"[^>]*>([^<]*)<\/string>/g)].map((m) => [m[1], m[2]]));
const aen = android("values");
const aes = android("values-es");
for (const key of ["movies_continue", "favorites_title", "detail_remove_continue", "nav_live_tv", "menu_movies", "menu_series"]) {
  check(en[key] === aen[key] && es[key] === aes[key], `${key} equals Android in both languages`);
}
for (const f of walk(join(root, "components", "screens", "home"), ".xml")) {
  const xml = readFileSync(f, "utf8").replace(/<!--[\s\S]*?-->/g, "");
  for (const m of xml.matchAll(/<Font\b[^>]*>/g)) {
    const size = Number(/size="(\d+)"/.exec(m[0])?.[1]);
    check([80, 60, 48, 40, 32].includes(size) && /uri="font:Medium(Bold)?SystemFont"/.test(m[0]), `${relative(root, f)}: font ${size} is a token size with a system font`);
  }
  for (const m of xml.matchAll(/<Label\b[^>]*>/g)) check(!/horizontalAlignment/.test(m[0]), `${relative(root, f)}: Label uses horizAlign`);
}

console.log(`RESULT home failed=${failed}`);
process.exit(failed === 0 ? 0 : 1);
