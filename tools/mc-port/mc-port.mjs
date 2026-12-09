#!/usr/bin/env node
"use strict";

/*
 * mc-port -- reproducible Minecraft source migration for this Eaglercraft workspace.
 *
 * The workspace keeps three trees:
 *   <baseline>/        unpatched decompiled Minecraft source for the old version
 *                      (this repository ships 26.2 in ./source)
 *   game/src/main/java Eaglercraft-patched Minecraft source for the old version
 *   <cache>/<ver>/src  unpatched decompiled Minecraft source for the new version
 *
 * The Eaglercraft delta is NOT guessed. It is derived by diffing the old baseline
 * against the patched tree, then re-applied to the new baseline with a real
 * three-way merge. Files that Eaglercraft adds are copied untouched. Files that
 * Eaglercraft deletes are deleted. Every merge result is checked, and conflicts
 * are reported as files plus conflict counts -- never silently discarded.
 *
 * Usage (from the repository root):
 *   node tools/mc-port/mc-port.mjs fetch 26.4
 *   node tools/mc-port/mc-port.mjs decompile 26.4
 *   node tools/mc-port/mc-port.mjs report --from 26.2 --to 26.4
 *   node tools/mc-port/mc-port.mjs port   --from 26.2 --to 26.4 [--dry-run]
 *
 * Sources are Mojang's official files. The client jar URL and SHA1 come from
 * https://launchermeta.mojang.com/mc/game/version_manifest_v2.json, and the
 * download is rejected unless the published SHA1 matches.
 */

import { execFileSync, spawnSync } from "node:child_process";
import { createHash } from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const REPO = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..", "..");
const CACHE = path.join(REPO, ".mc-port-cache");
const VERSION_MANIFEST = "https://launchermeta.mojang.com/mc/game/version_manifest_v2.json";
const VINEFLOWER_URL =
  "https://repo1.maven.org/maven2/org/vineflower/vineflower/1.12.0/vineflower-1.12.0.jar";
const VINEFLOWER_SHA256 =
  "1dfcfe974395734fa467ce620661c7623d05ba83670de0529b1fbd63ff548b9d";
const VINEFLOWER_FLAGS = ["--log-level=warn", "-dgs=1", "-rsy=1"];
const BASELINE_DIR = "source";
const PATCHED_DIR = path.join("game", "src", "main", "java");

function log(message) {
  process.stdout.write(`[mc-port] ${message}\n`);
}

function fail(message) {
  process.stderr.write(`[mc-port] ERROR: ${message}\n`);
  process.exit(1);
}

function ensureDir(dir) {
  fs.mkdirSync(dir, { recursive: true });
}

function sha1(file) {
  return createHash("sha1").update(fs.readFileSync(file)).digest("hex");
}

function sha256(file) {
  return createHash("sha256").update(fs.readFileSync(file)).digest("hex");
}

async function download(url, destination) {
  const response = await fetch(url);
  if (!response.ok) fail(`download failed (${response.status}): ${url}`);
  const bytes = Buffer.from(await response.arrayBuffer());
  ensureDir(path.dirname(destination));
  fs.writeFileSync(destination, bytes);
  return destination;
}

function parseArgs(argv) {
  const positional = [];
  const options = {};
  for (let i = 0; i < argv.length; ++i) {
    const item = argv[i];
    if (item.startsWith("--")) {
      const key = item.slice(2);
      if (key === "dry-run" || key === "force") {
        options[key] = true;
      } else {
        if (i + 1 >= argv.length) fail(`${item} requires a value`);
        options[key] = argv[++i];
      }
    } else {
      positional.push(item);
    }
  }
  return { positional, options };
}

function versionEntry(manifest, id) {
  const entry = manifest.versions.find((version) => version.id === id);
  if (!entry) fail(`version ${id} is not in Mojang's version manifest`);
  return entry;
}

async function readManifest(options = {}) {
  const cacheFile = path.join(CACHE, "version_manifest_v2.json");
  const maxAgeMs = 24 * 60 * 60 * 1000;
  // A permanently cached manifest hides new versions. Refresh after one day, or
  // immediately with --refresh.
  const stale = fs.existsSync(cacheFile)
    ? Date.now() - fs.statSync(cacheFile).mtimeMs > maxAgeMs
    : true;
  if (stale || options.refresh) await download(VERSION_MANIFEST, cacheFile);
  return JSON.parse(fs.readFileSync(cacheFile, "utf8"));
}

function versionDir(id) {
  return path.join(CACHE, id);
}

function baselineFor(id, options) {
  if (options.baseline) return path.resolve(REPO, options.baseline);
  if (id === "26.2" && fs.existsSync(path.join(REPO, BASELINE_DIR, "net"))) {
    return path.join(REPO, BASELINE_DIR);
  }
  return path.join(versionDir(id), "src");
}

// ---------------------------------------------------------------- fetch

async function commandFetch({ positional, options }) {
  const id = positional[0];
  if (!id) fail("fetch needs a version id, for example: fetch 26.4");
  const manifest = await readManifest(options);
  const entry = versionEntry(manifest, id);
  const versionJsonUrl = entry.url;
  const versionJsonFile = path.join(versionDir(id), "version.json");
  if (!fs.existsSync(versionJsonFile)) await download(versionJsonUrl, versionJsonFile);
  const versionJson = JSON.parse(fs.readFileSync(versionJsonFile, "utf8"));
  const client = versionJson.downloads && versionJson.downloads.client;
  if (!client) fail(`version ${id} has no client download`);
  const jar = path.join(versionDir(id), "client.jar");
  if (fs.existsSync(jar) && sha1(jar) === client.sha1 && !options.force) {
    log(`client.jar for ${id} already verified (sha1 ${client.sha1})`);
  } else {
    log(`downloading official client.jar for ${id} (${client.size} bytes)`);
    await download(client.url, jar);
    const actual = sha1(jar);
    if (actual !== client.sha1) fail(`SHA1 mismatch for ${id}: ${actual} != ${client.sha1}`);
    log(`verified client.jar sha1 ${actual}`);
  }
  const libraries = (versionJson.libraries || [])
    .filter((library) => library.downloads && library.downloads.artifact)
    .map((library) => {
      const artifact = library.downloads.artifact;
      return {
        name: library.name,
        path: artifact.path,
        url: artifact.url,
        sha1: artifact.sha1,
        size: artifact.size
      };
    });
  fs.writeFileSync(
    path.join(versionDir(id), "libraries.json"),
    JSON.stringify({ id, javaVersion: versionJson.javaVersion, libraries }, null, 2)
  );
  log(`${libraries.length} library artifacts recorded in ${path.relative(REPO, versionDir(id))}/libraries.json`);
  log(`Java requirement reported by Mojang: ${versionJson.javaVersion && versionJson.javaVersion.majorVersion}`);
}

// ----------------------------------------------------------- decompile

function javaCommand() {
  if (process.env.JAVA_HOME) {
    const candidate = path.join(process.env.JAVA_HOME, "bin", "java");
    if (fs.existsSync(candidate)) return candidate;
  }
  return "java";
}

async function vineflowerJar(options) {
  if (options.vineflower) return path.resolve(REPO, options.vineflower);
  const jar = path.join(CACHE, "tools", "vineflower-1.12.0.jar");
  if (!fs.existsSync(jar)) await download(VINEFLOWER_URL, jar);
  const actual = sha256(jar);
  if (actual !== VINEFLOWER_SHA256) fail(`Vineflower SHA256 mismatch: ${actual}`);
  return jar;
}

function countJava(dir) {
  let count = 0;
  const walk = (entry) => {
    for (const name of fs.readdirSync(entry, { withFileTypes: true })) {
      const full = path.join(entry, name.name);
      if (name.isDirectory()) walk(full);
      else if (name.name.endsWith(".java")) count += 1;
    }
  };
  if (fs.existsSync(dir)) walk(dir);
  return count;
}

async function commandDecompile({ positional, options }) {
  const id = positional[0];
  if (!id) fail("decompile needs a version id, for example: decompile 26.4");
  const dir = versionDir(id);
  const jar = path.join(dir, "client.jar");
  if (!fs.existsSync(jar)) fail(`missing ${path.relative(REPO, jar)}; run: fetch ${id}`);
  const vineflower = await vineflowerJar(options);
  const output = path.join(dir, options.output || "src");
  const heap = options.heap || "2600m";
  // Only the receipt written after a successful Vineflower run proves the tree is
  // complete. A non-empty directory can be a truncated run.
  const receipt = path.join(dir, "decompile-receipt.json");
  if (fs.existsSync(receipt) && !options.force) {
    const previous = JSON.parse(fs.readFileSync(receipt, "utf8"));
    const present = countJava(output);
    if (previous.files > 0 && present === previous.files) {
      log(`decompiled sources already present: ${present} files in ${path.relative(REPO, output)}`);
      return;
    }
    log(`previous decompile receipt lists ${previous.files} files but ${present} exist; decompiling again`);
  }
  fs.rmSync(output, { recursive: true, force: true });
  ensureDir(output);
  const started = Date.now();
  log(`decompiling ${id} with Vineflower (heap ${heap}) -> ${path.relative(REPO, output)}`);
  const env = { ...process.env, LANG: "C", LC_ALL: "C", TZ: "UTC" };
  const result = spawnSync(
    javaCommand(),
    [`-Xmx${heap}`, "-Xss8m", "-jar", vineflower, ...VINEFLOWER_FLAGS, jar, output],
    { stdio: ["ignore", "inherit", "inherit"], env }
  );
  if (result.status !== 0) fail(`Vineflower exited with status ${result.status}`);
  const files = countJava(output);
  const seconds = ((Date.now() - started) / 1000).toFixed(1);
  log(`decompiled ${files} Java files in ${seconds}s`);
  fs.writeFileSync(
    path.join(dir, "decompile-receipt.json"),
    JSON.stringify(
      { version: id, jarSha1: sha1(jar), vineflower, flags: VINEFLOWER_FLAGS, heap, files, seconds: Number(seconds) },
      null,
      2
    )
  );
}

// ------------------------------------------------------ tree walking

function javaFiles(root) {
  const files = new Map();
  const walk = (entry) => {
    for (const name of fs.readdirSync(entry, { withFileTypes: true })) {
      const full = path.join(entry, name.name);
      if (name.isDirectory()) walk(full);
      else if (name.name.endsWith(".java")) files.set(path.relative(root, full).split(path.sep).join("/"), full);
    }
  };
  if (fs.existsSync(root)) walk(root);
  return files;
}

function relativeToRepo(file) {
  return path.relative(REPO, file).split(path.sep).join("/");
}

function digestTree(root) {
  const digests = new Map();
  for (const [relative, file] of javaFiles(root)) {
    digests.set(relative, createHash("sha1").update(fs.readFileSync(file)).digest("hex"));
  }
  return digests;
}

function diffDigests(oldTree, newTree) {
  const added = [];
  const removed = [];
  const modified = [];
  for (const [relative, digest] of newTree) {
    if (!oldTree.has(relative)) added.push(relative);
    else if (oldTree.get(relative) !== digest) modified.push(relative);
  }
  for (const relative of oldTree.keys()) {
    if (!newTree.has(relative)) removed.push(relative);
  }
  return { added: added.sort(), removed: removed.sort(), modified: modified.sort() };
}

// -------------------------------------------------------- patch report

function commandReport({ positional, options }) {
  const from = options.from;
  const to = options.to;
  if (!from || !to) fail("report needs --from and --to");
  const oldRoot = baselineFor(from, options);
  const newRoot = baselineFor(to, options);
  if (!fs.existsSync(newRoot)) fail(`missing new baseline ${relativeToRepo(newRoot)}; run: fetch/decompile ${to}`);
  // One hash pass per tree. Reading both 7,000-file trees five times was slow on
  // overlay filesystems and made the report harder to reason about.
  const oldTree = digestTree(oldRoot);
  const newTree = digestTree(newRoot);
  const patchedTree = digestTree(path.join(REPO, PATCHED_DIR));
  const vanilla = diffDigests(oldTree, newTree);
  const eaglerAdditions = [];
  const eaglerModifications = [];
  for (const [relative, digest] of patchedTree) {
    if (!oldTree.has(relative)) {
      eaglerAdditions.push(relative);
    } else if (oldTree.get(relative) !== digest) {
      // Only files whose bytes differ are Eaglercraft modifications. Counting
      // every overridden path would report 7052 "modifications" instead of 572.
      eaglerModifications.push(relative);
    }
  }
  const removedByEagler = [];
  for (const relative of oldTree.keys()) {
    if (!patchedTree.has(relative)) removedByEagler.push(relative);
  }
  const patchedFilesMissingFromNewVersion = eaglerModifications.filter((relative) => !newTree.has(relative));
  const report = {
    from,
    to,
    baselines: { from: relativeToRepo(oldRoot), to: relativeToRepo(newRoot) },
    vanillaChanges: {
      javaFiles: { from: oldTree.size, to: newTree.size },
      added: vanilla.added.length,
      removed: vanilla.removed.length,
      modified: vanilla.modified.length
    },
    eaglerDelta: {
      additions: eaglerAdditions.length,
      modifications: eaglerModifications.length,
      deletions: removedByEagler.length,
      modifiedFilesAlsoChangedUpstream: eaglerModifications.filter((relative) => vanilla.modified.includes(relative)).length,
      modifiedFilesGoneFromNewVersion: patchedFilesMissingFromNewVersion.length
    },
    samples: {
      vanillaAdded: vanilla.added.slice(0, 20),
      vanillaRemoved: vanilla.removed.slice(0, 20),
      vanillaModified: vanilla.modified.slice(0, 20),
      patchedFilesGoneFromNewVersion: patchedFilesMissingFromNewVersion.slice(0, 20)
    }
  };
  const file = path.join(CACHE, `report-${from}-to-${to}.json`);
  fs.writeFileSync(file, JSON.stringify(report, null, 2));
  log(`report written to ${relativeToRepo(file)}`);
  log(JSON.stringify(report.vanillaChanges, null, 2));
  log(JSON.stringify(report.eaglerDelta, null, 2));
}

// ---------------------------------------------------------------- port

function commandPort({ positional, options }) {
  const from = options.from;
  const to = options.to;
  if (!from || !to) fail("port needs --from and --to");
  const oldRoot = baselineFor(from, options);
  const newRoot = baselineFor(to, options);
  const patchedRoot = path.join(REPO, PATCHED_DIR);
  if (!fs.existsSync(newRoot)) fail(`missing new baseline ${relativeToRepo(newRoot)}; run: fetch/decompile ${to}`);
  if (!fs.existsSync(oldRoot)) fail(`missing old baseline ${relativeToRepo(oldRoot)}`);
  const dryRun = Boolean(options["dry-run"]);
  const output = path.resolve(REPO, options.output || path.join(CACHE, `${to}-port`, "game-java"));
  const work = path.resolve(REPO, options.work || path.join(CACHE, `${to}-port`, "merge-work"));
  fs.rmSync(work, { recursive: true, force: true });
  ensureDir(work);
  if (!dryRun) {
    fs.rmSync(output, { recursive: true, force: true });
    ensureDir(output);
  }

  const newFiles = javaFiles(newRoot);
  const oldFiles = javaFiles(oldRoot);
  const patchedFiles = javaFiles(patchedRoot);

  const result = {
    from,
    to,
    oldBaseline: relativeToRepo(oldRoot),
    newBaseline: relativeToRepo(newRoot),
    output: relativeToRepo(output),
    dryRun,
    files: { oldBaseline: oldFiles.size, newBaseline: newFiles.size, patched: patchedFiles.size },
    clean: 0,
    appliedWithConflicts: [],
    added: [],
    deleted: [],
    unchanged: 0,
    removedUpstream: [],
    failed: []
  };

  const copied = new Set();
  // 1. Copy the new baseline, then overlay the Eaglercraft delta. A dry run never
  // touches the output tree; it still merges in the scratch directory to count
  // conflicts accurately.
  for (const relative of newFiles.keys()) {
    if (!dryRun) {
      const destination = path.join(output, relative);
      ensureDir(path.dirname(destination));
      fs.copyFileSync(newFiles.get(relative), destination);
    }
    copied.add(relative);
  }

  for (const [relative, patchedFile] of patchedFiles) {
    const oldBase = oldFiles.get(relative);
    if (!oldBase) {
      // Eaglercraft addition: keep it verbatim.
      if (!dryRun) {
        const destination = path.join(output, relative);
        ensureDir(path.dirname(destination));
        fs.copyFileSync(patchedFile, destination);
      }
      result.added.push(relative);
      continue;
    }
    const newBase = newFiles.get(relative);
    if (!newBase) {
      // Minecraft 26.4 removed this class. Deleting it keeps the tree a real
      // 26.4 tree; the compile report then names every caller that still needs
      // a decision. Copying the 26.2 file here would mix two game versions.
      result.removedUpstream.push(relative);
      if (!dryRun) fs.rmSync(path.join(output, relative), { force: true });
      continue;
    }
    if (fs.readFileSync(oldBase).equals(fs.readFileSync(patchedFile))) {
      result.unchanged += 1;
      continue;
    }
    if (fs.readFileSync(oldBase).equals(fs.readFileSync(newBase))) {
      // Upstream did not touch the file: the patch is exact.
      if (!dryRun) fs.copyFileSync(patchedFile, path.join(output, relative));
      result.clean += 1;
      continue;
    }
    const current = path.join(work, "current.java");
    const base = path.join(work, "base.java");
    const other = path.join(work, "other.java");
    fs.writeFileSync(current, fs.readFileSync(newBase));
    fs.writeFileSync(base, fs.readFileSync(oldBase));
    fs.writeFileSync(other, fs.readFileSync(patchedFile));
    const merge = spawnSync("git", ["merge-file", "-p", "--diff3", current, base, other], {
      maxBuffer: 1024 * 1024 * 256
    });
    if (merge.error) fail(`git merge-file failed: ${merge.error.message}`);
    if (merge.status === null) fail("git merge-file produced no status");
    const merged = merge.stdout;
    const conflicts = merge.status > 0 ? merge.status : 0;
    if (merge.status < 0) {
      result.failed.push({ file: relative, status: merge.status });
      if (!dryRun) fs.copyFileSync(patchedFile, path.join(output, relative));
      continue;
    }
    if (!dryRun) fs.writeFileSync(path.join(output, relative), merged);
    if (conflicts > 0) result.appliedWithConflicts.push({ file: relative, conflicts });
    else result.clean += 1;
  }

  // 2. Eaglercraft deletions.
  for (const relative of oldFiles.keys()) {
    if (patchedFiles.has(relative)) continue;
    result.deleted.push(relative);
    if (!dryRun) fs.rmSync(path.join(output, relative), { force: true });
  }

  result.removedUpstream.sort();
  const totalConflicts = result.appliedWithConflicts.reduce((sum, entry) => sum + entry.conflicts, 0);
  result.totals = {
    copied: copied.size,
    clean: result.clean,
    added: result.added.length,
    deleted: result.deleted.length,
    conflictedFiles: result.appliedWithConflicts.length,
    conflicts: totalConflicts,
    removedUpstream: result.removedUpstream.length,
    failed: result.failed.length
  };
  const reportFile = path.join(CACHE, `port-${from}-to-${to}.json`);
  fs.writeFileSync(reportFile, JSON.stringify(result, null, 2));
  log(`port report written to ${relativeToRepo(reportFile)}`);
  log(JSON.stringify(result.totals, null, 2));
  if (totalConflicts > 0) {
    log(`${totalConflicts} merge conflicts in ${result.appliedWithConflicts.length} files need a human decision;`);
    log(`the merged files keep diff3 markers so nothing is lost.`);
  }
  if (!dryRun) log(`migrated source tree: ${relativeToRepo(output)}`);
}

// ---------------------------------------------------------------- main

async function main() {
  const [command, ...rest] = process.argv.slice(2);
  const parsed = parseArgs(rest);
  ensureDir(CACHE);
  switch (command) {
    case "fetch":
      await commandFetch(parsed);
      break;
    case "decompile":
      await commandDecompile(parsed);
      break;
    case "report":
      commandReport(parsed);
      break;
    case "port":
      commandPort(parsed);
      break;
    case "--help":
    case "-h":
    case undefined:
      process.stdout.write(
        "usage: node tools/mc-port/mc-port.mjs <fetch|decompile|report|port> [options]\n" +
          "  fetch <id>                       download and verify Mojang's official client jar\n" +
          "  decompile <id> [--heap 2600m]    decompile with Vineflower 1.12.0\n" +
          "  report --from <id> --to <id>     compare baselines and the Eaglercraft delta\n" +
          "  port --from <id> --to <id>       apply the Eaglercraft delta to the new baseline\n" +
          "       [--output DIR] [--work DIR] [--dry-run]\n" +
          "  --baseline DIR                   override the old baseline directory\n"
      );
      break;
    default:
      fail(`unknown command: ${command}`);
  }
}

main().catch((error) => fail(error.stack || String(error)));
