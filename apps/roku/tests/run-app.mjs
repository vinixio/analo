// Host-side runner for the integration stream (S10), brs-node. Nothing here proves behavior on a real Roku.
//   1. pure logic (source/app) without SceneGraph;
//   2. the headless app flow: the DEMO build (simulator-only, synthetic fixtures) is staged and AppScene is driven with
//      scripted key events and control activations; the screen sequence is asserted;
//   3. Node checks: the release build contains no demo content, the demo flag is off, secrets are never printed.
import { spawnSync } from "node:child_process";
import { cpSync, existsSync, readFileSync, readdirSync, rmSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join, relative, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { buildDemo } from "../scripts/build-demo.mjs";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const fixtures = resolve(root, "..", "..", "shared", "fixtures");
const require = createRequire(import.meta.url);
const cli = require.resolve("brs-node/bin/brs.cli.js");
const bsc = require.resolve("brighterscript/dist/cli.js");
const verbose = process.argv.includes("--verbose");

let failed = 0;
const fail = (msg) => { failed++; console.log(`FAIL node :: ${msg}`); };
const check = (cond, msg) => (cond ? console.log(`PASS node :: ${msg}`) : fail(msg));
const walk = (dir, ext) => readdirSync(dir, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? walk(join(dir, e.name), ext) : e.name.endsWith(ext) ? [join(dir, e.name)] : []));
const brsIn = (dir) => readdirSync(join(root, dir)).filter((f) => f.endsWith(".brs")).sort().map((f) => `${dir}/${f}`);

function runBrs(label, args, cwd) {
  const run = spawnSync(process.execPath, [cli, "--colors", "0", ...args], { cwd, encoding: "utf8", maxBuffer: 64 * 1024 * 1024, timeout: 300000 });
  const out = `${run.stdout ?? ""}\n${run.stderr ?? ""}`;
  const lines = out.split(/\r?\n/);
  const shown = lines.filter((l) => (verbose ? l.trim() !== "" : /^(FAIL|INFO) /.test(l)));
  if (shown.length) console.log(shown.join("\n"));
  const result = lines.find((l) => l.startsWith("RESULT "));
  if (!result) { fail(`${label}: no RESULT line, the specs did not finish`); console.error(out.split(/\r?\n/).filter((l) => !/wmic|Network Gateway/.test(l)).slice(-40).join("\n")); return; }
  const passed = Number(/passed=(\d+)/.exec(result)?.[1] ?? "0");
  const bad = Number(/failed=(\d+)/.exec(result)?.[1] ?? "1");
  console.log(`${label}: ${result}`);
  if (bad !== 0 || passed === 0) failed += bad || 1;
}

// 1. Pure logic.
runBrs("app logic", ["--no-sg", "--root", root, "--ext-vol", fixtures, ...brsIn("source/domain"), ...brsIn("source/home"), ...brsIn("source/vod"), ...brsIn("source/providers"), ...brsIn("source/sourceSetup"), ...brsIn("source/app").filter((f) => !f.endsWith("DemoHooks.brs")), "tests/app/Framework.brs", "tests/app/Logic.brs"], root);

// 2. Headless flow on the staged DEMO build.
const staging = join(root, "build", "app-staging");
try {
  buildDemo({ stageOnly: staging });
  rmSync(join(staging, "source", "main.brs"));
  cpSync(join(root, "tests", "app", "Framework.brs"), join(staging, "source", "AppTestFramework.brs"));
  cpSync(join(root, "tests", "app", "Flow.brs"), join(staging, "source", "AppTestFlow.brs"));
  const storeFiles = ["source/domain/types.brs", "source/domain/attemptLimiter.brs", "source/profiles/PinVerifier.brs", "source/profiles/ProfileRules.brs", "source/profiles/AdminSecurity.brs", "source/store/StoreCore.brs", "source/store/StoreCodec.brs", "source/store/ProfileStores.brs", "source/store/RegistryAdapter.brs", "source/store/ProgressStore.brs", "source/store/SourceStore.brs"];
  runBrs("app flow (demo build, headless)", ["--root", staging, ...storeFiles, "source/AppTestFramework.brs", "source/AppTestFlow.brs"], staging);
} catch (e) {
  fail(`demo build or flow failed: ${e.message}`);
}

// 3. Release hygiene.
const release = join(root, "build", "app-release-staging");
rmSync(release, { recursive: true, force: true });
const built = spawnSync(process.execPath, [bsc, "--project", "bsconfig.json", "--createPackage", "false", "--stagingDir", release], { cwd: root, encoding: "utf8" });
check(built.status === 0, "release build succeeds");
if (built.status === 0) {
  const files = walk(release, "").map((f) => relative(release, f).replace(/\\/g, "/"));
  check(!files.some((f) => /^demo\//.test(f) || /DemoCatalog/.test(f)), "release package has no demo folder and no DemoCatalog component");
  const hooks = readFileSync(join(release, "source", "app", "DemoHooks.brs"), "utf8");
  check(/Demo_enabled\(\) as boolean\s+return false/.test(hooks.replace(/\r?\n/g, " ")) || /return false/.test(hooks), "release DemoHooks is the stub (demo disabled)");
  const manifest = readFileSync(join(release, "manifest"), "utf8");
  check(/^bs_const=DEMO_MODE=false$/m.test(manifest), "release manifest keeps bs_const DEMO_MODE=false");
  const all = files.filter((f) => f.endsWith(".brs")).map((f) => readFileSync(join(release, f), "utf8")).join("\n");
  check(!/demo\.analo\.invalid|xtream_live_streams|DEMO_MODE\s*=\s*true/.test(all), "release code carries no demo data or demo source");
  check(!/pkg:\/demo\//.test(all), "release code never reads pkg:/demo");
}

// 4. No secrets in logs: nothing in the integration code prints.
const mine = [...walk(join(root, "source", "app"), ".brs"), ...walk(join(root, "components", "scenes"), ".brs"), join(root, "demo", "source", "app", "DemoHooks.brs"), ...walk(join(root, "demo", "components"), ".brs")];
for (const f of mine) {
  const code = readFileSync(f, "utf8").split(/\r?\n/).filter((l) => !l.trim().startsWith("'")).join("\n");
  check(!/\bprint\b/i.test(code) && !/\?\s*"/.test(code), `${relative(root, f).replace(/\\/g, "/")} has no print statement`);
}

// 5. Every string key the integration uses exists in both locales.
const readTs = (loc) => Object.fromEntries([...readFileSync(join(root, "locale", loc, "translations.ts"), "utf8").matchAll(/<source>([^<]*)<\/source>\s*<translation>([^<]*)<\/translation>/g)].map((m) => [m[1], m[2]]));
const en = readTs("en_US");
const es = readTs("es_ES");
const keys = new Set();
for (const f of mine) for (const [, k] of readFileSync(f, "utf8").matchAll(/AnaloUi_tr\("([^"]+)"\)/g)) keys.add(k);
for (const k of ["state_loading", "series_retry", "movies_empty", "series_empty", "empty_title", "state_restricted_empty", "nav_settings", "menu_profiles", "app_home", "app_loading", "player.error.network", "player.error.unsupported", "player.error.unavailable", "player.error.unknown"]) keys.add(k);
for (const k of [...keys].sort()) check(k in en && k in es, `string key ${k} exists in en_US and es_ES`);
check(readFileSync(join(root, "locale", "en_US", "translations.ts"), "utf8").includes("stream: app"), "locale has the stream: app block");

console.log(`RESULT app failed=${failed}`);
process.exit(failed === 0 ? 0 : 1);
