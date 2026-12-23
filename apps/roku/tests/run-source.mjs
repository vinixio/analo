// Host-side runner for the source stream (S7b), brs-node. Nothing here proves behavior on a real Roku.
//   1. pure helpers (source/sourceSetup) without SceneGraph;
//   2. SceneGraph smoke test of components/screens/source on the staged build;
//   3. Node checks: no print in the stream's code, tr() keys defined in both locales.
import { spawnSync } from "node:child_process";
import { cpSync, mkdirSync, readFileSync, readdirSync, rmSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join, relative, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const require = createRequire(import.meta.url);
const cli = require.resolve("brs-node/bin/brs.cli.js");
const bsc = require.resolve("brighterscript/dist/cli.js");
const verbose = process.argv.includes("--verbose");

let failed = 0;
const fail = (m) => { failed++; console.log(`FAIL node :: ${m}`); };
const check = (c, m) => (c ? console.log(`PASS node :: ${m}`) : fail(m));
const walk = (dir, ext) =>
  readdirSync(dir, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? walk(join(dir, e.name), ext) : e.name.endsWith(ext) ? [join(dir, e.name)] : []));

function runBrs(args, cwd, label) {
  const run = spawnSync(process.execPath, [cli, "--colors", "0", ...args], { cwd, encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
  const out = `${run.stdout ?? ""}\n${run.stderr ?? ""}`;
  const lines = out.split(/\r?\n/);
  const shown = lines.filter((l) => (verbose ? l.trim() !== "" : /^(FAIL|INFO) /.test(l)));
  if (shown.length) console.log(shown.join("\n"));
  const result = lines.find((l) => l.startsWith("RESULT "));
  if (!result) { fail(`${label}: no RESULT line; the specs did not finish`); console.error(out); return; }
  console.log(`${label}: ${result}`);
  const n = Number(/failed=(\d+)/.exec(result)?.[1] ?? "1");
  const passed = Number(/passed=(\d+)/.exec(result)?.[1] ?? "0");
  if (passed === 0) fail(`${label}: zero tests ran`);
  failed += n;
}

runBrs(["--no-sg", "--root", root, "source/sourceSetup/SourceSetup.brs", "tests/source/Framework.brs", "tests/source/Specs.brs"], root, "helpers");

const staging = join(root, "build", "source-staging");
rmSync(staging, { recursive: true, force: true });
const built = spawnSync(process.execPath, [bsc, "--project", "bsconfig.json", "--createPackage", "false", "--stagingDir", staging], { cwd: root, encoding: "utf8" });
if (built.status !== 0) {
  fail(`bsc failed: ${built.stdout}${built.stderr}`);
} else {
  rmSync(join(staging, "source", "main.brs"));
  cpSync(join(root, "tests", "source", "Framework.brs"), join(staging, "source", "SrcTestFramework.brs"));
  cpSync(join(root, "tests", "source", "Smoke.brs"), join(staging, "source", "SrcTestSmoke.brs"));
  const files = [...readdirSync(join(staging, "source", "ui")).map((f) => `source/ui/${f}`), "source/sourceSetup/SourceSetup.brs", "source/SrcTestFramework.brs", "source/SrcTestSmoke.brs"];
  runBrs([...files, "--root", staging], staging, "smoke");
}

// Secrets must never be printed: no print statement in this stream's runtime code.
const mine = [...walk(join(root, "source", "sourceSetup"), ".brs"), ...walk(join(root, "components", "screens", "source"), ".brs")];
for (const f of mine) {
  const code = readFileSync(f, "utf8").split(/\r?\n/).filter((l) => !l.trim().startsWith("'")).join("\n");
  check(!/\bprint\b/i.test(code) && !/\?\s*"/.test(code), `${relative(root, f)} has no print statement`);
}

const readTs = (loc) => Object.fromEntries([...readFileSync(join(root, "locale", loc, "translations.ts"), "utf8").matchAll(/<source>([^<]*)<\/source>\s*<translation>([^<]*)<\/translation>/g)].map((m) => [m[1], m[2]]));
const en = readTs("en_US"), es = readTs("es_ES");
const extra = ["language_name_en", "language_name_es"];
for (const f of mine) {
  for (const [, key] of readFileSync(f, "utf8").matchAll(/AnaloUi_tr\("([^"]+)"\)/g)) {
    check(key in en && key in es, `${relative(root, f)}: ${key} exists in en_US and es_ES`);
  }
}
for (const k of extra) check(k in en && k in es, `${k} exists in both locales`);
check(readFileSync(join(root, "locale", "en_US", "translations.ts"), "utf8").includes("stream: source"), "locale has the stream: source block");

console.log(`RESULT source failed=${failed}`);
process.exit(failed === 0 ? 0 : 1);
