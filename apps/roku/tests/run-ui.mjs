// Host-side UI runner (brs-node). Three checks, none of which proves behavior on a real Roku:
//   1. pure helpers (source/ui) on the BrightScript interpreter without SceneGraph;
//   2. a SceneGraph smoke test of the components, run on the staged build (components need the bsc output);
//   3. cross-file checks in Node: tokens against core/designsystem, locale parity with the Android strings,
//      XML rules (Label alignment field, fonts match the tokens), and tr() keys used by the components.
import { spawnSync } from "node:child_process";
import { cpSync, mkdirSync, readFileSync, readdirSync, rmSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join, relative, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const repo = resolve(root, "..", "..");
const require = createRequire(import.meta.url);
const cli = require.resolve("brs-node/bin/brs.cli.js");
const bsc = require.resolve("brighterscript/dist/cli.js");
const verbose = process.argv.includes("--verbose");

let failed = 0;
const fail = (msg) => {
  failed++;
  console.log(`FAIL node :: ${msg}`);
};
const pass = (msg) => console.log(`PASS node :: ${msg}`);
const check = (cond, msg) => (cond ? pass(msg) : fail(msg));

const brsFiles = (dir) =>
  readdirSync(join(root, dir))
    .filter((f) => f.endsWith(".brs"))
    .sort()
    .map((f) => `${dir}/${f}`);
const walk = (dir, ext) =>
  readdirSync(dir, { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? walk(join(dir, e.name), ext) : e.name.endsWith(ext) ? [join(dir, e.name)] : [],
  );

function runBrs(args, cwd) {
  const run = spawnSync(process.execPath, [cli, "--colors", "0", ...args], {
    cwd,
    encoding: "utf8",
    maxBuffer: 64 * 1024 * 1024,
  });
  const out = `${run.stdout ?? ""}\n${run.stderr ?? ""}`;
  const lines = out.split(/\r?\n/);
  const shown = lines.filter((l) => (verbose ? l.trim() !== "" : /^(FAIL|INFO) /.test(l)));
  if (shown.length) console.log(shown.join("\n"));
  const result = lines.find((l) => l.startsWith("RESULT "));
  if (!result) {
    fail("no RESULT line; the specs did not finish. Interpreter output follows.");
    console.error(out);
    return { lines, ok: false };
  }
  console.log(`${args.includes("--no-sg") ? "helpers" : "smoke"}: ${result}`);
  const n = Number(/failed=(\d+)/.exec(result)?.[1] ?? "1");
  if (n !== 0) failed += n;
  return { lines, ok: n === 0 };
}

// 1. Pure helpers.
const helpers = runBrs(
  ["--no-sg", "--root", root, ...brsFiles("source/ui").filter((f) => !f.endsWith("UiText.brs")), "tests/ui/Framework.brs", "tests/ui/Specs.brs"],
  root,
);

// 2. SceneGraph smoke test on the staged build.
const staging = join(root, "build", "ui-staging");
rmSync(staging, { recursive: true, force: true });
const built = spawnSync(process.execPath, [bsc, "--project", "bsconfig.json", "--createPackage", "false", "--stagingDir", staging], {
  cwd: root,
  encoding: "utf8",
});
if (built.status !== 0) {
  fail(`bsc failed: ${built.stdout}${built.stderr}`);
} else {
  rmSync(join(staging, "source", "main.brs"));
  mkdirSync(join(staging, "tests"), { recursive: true });
  cpSync(join(root, "tests", "ui", "Framework.brs"), join(staging, "source", "UiTestFramework.brs"));
  cpSync(join(root, "tests", "ui", "Smoke.brs"), join(staging, "source", "UiTestSmoke.brs"));
  const stagedUi = readdirSync(join(staging, "source", "ui")).map((f) => `source/ui/${f}`);
  runBrs([...stagedUi, "source/UiTestFramework.brs", "source/UiTestSmoke.brs", "--root", staging], staging);
}

// 3. Cross-file checks.
const kotlin = (p) => readFileSync(join(repo, "core", "designsystem", "src", "main", "kotlin", "app", "analo", "designsystem", p), "utf8");
const tokensLine = helpers.lines.find((l) => l.startsWith("TOKENS "));
if (!tokensLine) {
  fail("the helper run printed no TOKENS line");
} else {
  const tokens = JSON.parse(tokensLine.slice("TOKENS ".length));
  const camel = (s) => s;
  const kt = [...kotlin("AnaloColors.kt").matchAll(/val (\w+): Color = Color\(0xFF([0-9A-Fa-f]{6})\)/g)];
  check(kt.length >= 15, `read ${kt.length} Android color tokens`);
  for (const [, name, hex] of kt) {
    check(tokens.colors[camel(name)]?.toUpperCase() === `0X${hex.toUpperCase()}FF`, `color ${name} matches Android (#${hex.toUpperCase()})`);
  }
  const sizes = Object.fromEntries([...kotlin("AnaloTheme.kt").matchAll(/val (\w+) = TextStyle\([^)]*fontSize = (\d+)\.sp/g)].map((m) => [m[1], Number(m[2])]));
  for (const name of ["display", "screenTitle", "sectionTitle", "body", "metadata"]) {
    check(tokens.type[name]?.size === sizes[name] * 2, `type ${name} is the Android ${sizes[name]} sp at 2x`);
  }
}

// Locale parity and Android agreement.
const readTs = (loc) =>
  Object.fromEntries(
    [...readFileSync(join(root, "locale", loc, "translations.ts"), "utf8").matchAll(/<source>([^<]*)<\/source>\s*<translation>([^<]*)<\/translation>/g)].map(
      (m) => [m[1], m[2].replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&amp;/g, "&")],
    ),
  );
const readAndroid = (p) =>
  Object.fromEntries([...readFileSync(join(repo, "apps", "android", "src", "main", "res", p, "strings.xml"), "utf8").matchAll(/<string name="([a-z0-9_]+)"[^>]*>([^<]*)<\/string>/g)].map((m) => [m[1], m[2]]));
const en = readTs("en_US");
const es = readTs("es_ES");
const androidEn = readAndroid("values");
const androidEs = readAndroid("values-es");
check(JSON.stringify(Object.keys(en).sort()) === JSON.stringify(Object.keys(es).sort()), "en_US and es_ES define the same keys");
for (const key of Object.keys(en)) {
  if (key in androidEn) {
    check(en[key] === androidEn[key], `en ${key} equals Android`);
    check(es[key] === androidEs[key], `es ${key} equals Android`);
  }
  check(en[key] !== "", `${key} is not empty`);
}
const strings = new Set(Object.keys(en));
for (const f of walk(join(root, "components"), ".brs")) {
  for (const [, key] of readFileSync(f, "utf8").matchAll(/AnaloUi_tr\("([^"]+)"\)/g)) {
    check(strings.has(key), `${relative(root, f)} uses a defined key: ${key}`);
  }
}

// XML rules.
const tokenSizes = new Set([80, 60, 48, 40, 32]);
for (const f of walk(join(root, "components"), ".xml")) {
  const xml = readFileSync(f, "utf8").replace(/<!--[\s\S]*?-->/g, "");
  const rel = relative(root, f);
  for (const m of xml.matchAll(/<Label\b[^>]*>/g)) {
    check(!/horizontalAlignment/.test(m[0]), `${rel}: Label uses horizAlign, not the LayoutGroup field horizontalAlignment`);
  }
  for (const m of xml.matchAll(/<Font\b[^>]*>/g)) {
    const size = Number(/size="(\d+)"/.exec(m[0])?.[1]);
    check(tokenSizes.has(size), `${rel}: Font size ${size} is a token size`);
    check(/uri="font:Medium(Bold)?SystemFont"/.test(m[0]), `${rel}: Font uses a system font`);
  }
}
check(readFileSync(join(root, "bsconfig.json"), "utf8").includes('"locale/**/*"'), "bsconfig packages the locale folder");

console.log(`RESULT ui failed=${failed}`);
process.exit(failed === 0 ? 0 : 1);
