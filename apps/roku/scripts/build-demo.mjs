// Builds the SIMULATOR-ONLY demo package: build/analo-roku-demo.zip.
//
// The demo build is the normal app plus (1) bs_const DEMO_MODE=true, (2) demo/source and demo/components copied over the
// project, and (3) synthetic fixtures from tests/fixtures packaged under pkg:/demo/data. The regular build
// (npm run build) never contains any of this: bs_const DEMO_MODE is false and the demo/ folder is not in bsconfig.json.
//
//   node scripts/build-demo.mjs                      -> build/analo-roku-demo.zip
//   node scripts/build-demo.mjs --stage <dir>        -> only the staged files in <dir> (used by tests/run-app.mjs)
//   ANALO_DEMO_STREAM_URL=https://... node scripts/build-demo.mjs   -> every stream resolves to that URL (manifest demo_stream_url)
import { cpSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { createRequire } from "node:module";
import { spawnSync } from "node:child_process";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const require = createRequire(import.meta.url);
const bsc = require.resolve("brighterscript/dist/cli.js");

export function buildDemo({ stageOnly = null } = {}) {
  const src = join(root, "build", "demo-src");
  rmSync(src, { recursive: true, force: true });
  mkdirSync(src, { recursive: true });
  for (const p of ["images", "source", "components", "locale"]) cpSync(join(root, p), join(src, p), { recursive: true });
  cpSync(join(root, "demo", "source"), join(src, "source"), { recursive: true });
  cpSync(join(root, "demo", "components"), join(src, "components"), { recursive: true });
  const data = join(src, "demo", "data");
  mkdirSync(data, { recursive: true });
  for (const f of readdirSync(join(root, "tests", "fixtures")).filter((n) => /^xtream_.*\.json$/.test(n))) cpSync(join(root, "tests", "fixtures", f), join(data, f));

  let manifest = readFileSync(join(root, "manifest"), "utf8").replace(/\r\n/g, "\n");
  manifest = manifest.replace(/^bs_const=.*$/m, "bs_const=DEMO_MODE=true");
  manifest = manifest.replace(/^title=.*$/m, "title=analo. demo");
  if (process.env.ANALO_DEMO_STREAM_URL) manifest += `demo_stream_url=${process.env.ANALO_DEMO_STREAM_URL}\n`;
  writeFileSync(join(src, "manifest"), manifest);

  const stagingDir = stageOnly ? resolve(stageOnly) : join(root, "build", "demo-staging");
  const config = {
    rootDir: src,
    files: ["manifest", "images/channel-icon_*.png", "images/splash-screen_*.png", "source/**/*", "components/**/*", "locale/**/*", "demo/data/*"],
    stagingDir,
    outFile: join(root, "build", "analo-roku-demo.zip"),
    createPackage: !stageOnly,
    autoImportComponentScript: true,
  };
  writeFileSync(join(src, "bsconfig.json"), JSON.stringify(config, null, 2));
  rmSync(stagingDir, { recursive: true, force: true });
  const r = spawnSync(process.execPath, [bsc, "--project", join(src, "bsconfig.json")], { cwd: src, encoding: "utf8" });
  if (r.status !== 0) {
    console.error(r.stdout, r.stderr);
    throw new Error("demo build failed");
  }
  return { stagingDir, zip: config.outFile };
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const i = process.argv.indexOf("--stage");
  const out = buildDemo({ stageOnly: i >= 0 ? process.argv[i + 1] : null });
  console.log(i >= 0 ? `Staged demo build in ${out.stagingDir}` : `Demo package: ${out.zip} (simulator only, never a release)`);
}
