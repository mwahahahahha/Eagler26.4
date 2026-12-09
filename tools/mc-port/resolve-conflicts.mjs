#!/usr/bin/env node
// Resolve the conflict markers left by the 26.4 port.
//
// Policy, in order:
//   1. both sides are imports only -> union them;
//   2. only one side is non-empty -> keep that side;
//   3. anything else -> keep the 26.4 upstream side and record the dropped
//      Eaglercraft hunk so it can be re-ported by hand.
//
// The output is a starting base, not a finished port. A conflict that splits a
// method can still leave invalid code, so the port step also replaces every
// conflicted file with the pure new-version source (see
// docs/port-26.4-replaced-files.txt). Every dropped hunk is listed in the report.
import fs from "node:fs";
import path from "node:path";

const root = process.argv[2] || "game/src/main/java";
const reportPath = process.argv[3] || "docs/port-26.4-resolution.json";

const stats = {
  files: 0,
  blocks: 0,
  importUnions: 0,
  keptOurs: 0,
  keptTheirs: 0,
  restoredUpstream: 0,
  dropped: 0,
  droppedByFile: {},
};

function walk(dir, out = []) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) walk(full, out);
    else if (entry.name.endsWith(".java")) out.push(full);
  }
  return out;
}

function isImport(line) {
  return /^\s*import\s/.test(line);
}

function dedupe(lines) {
  const seen = new Set();
  const out = [];
  for (const line of lines) {
    const key = line.trim();
    if (!key || seen.has(key)) continue;
    seen.add(key);
    out.push(line);
  }
  return out;
}

function resolveFile(file) {
  const rel = path.relative(root, file);
  const text = fs.readFileSync(file, "utf8");
  if (!text.includes("<<<<<<< ")) return null;
  const lines = text.split("\n");
  const out = [];

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    if (!line.startsWith("<<<<<<< ")) {
      out.push(line);
      continue;
    }
    const ours = [];
    const theirs = [];
    i++;
    while (i < lines.length && !lines[i].startsWith("||||||| ")) ours.push(lines[i++]);
    if (i < lines.length && lines[i].startsWith("||||||| ")) {
      i++;
      while (i < lines.length && lines[i] !== "=======") i++;
    }
    if (i < lines.length && lines[i] === "=======") {
      i++;
      while (i < lines.length && !lines[i].startsWith(">>>>>>> ")) theirs.push(lines[i++]);
    }

    stats.blocks++;
    const oursCode = ours.filter((value) => value.trim());
    const theirsCode = theirs.filter((value) => value.trim());
    let chosen;

    if (oursCode.length && theirsCode.length && oursCode.every(isImport) && theirsCode.every(isImport)) {
      chosen = dedupe([...oursCode, ...theirsCode]);
      stats.importUnions++;
    } else if (!oursCode.length && theirsCode.length) {
      chosen = theirs;
      stats.restoredUpstream++;
      stats.keptTheirs++;
    } else if (oursCode.length && !theirsCode.length) {
      chosen = ours;
      stats.keptOurs++;
    } else {
      chosen = theirs;
      stats.keptTheirs++;
      stats.dropped++;
      stats.droppedByFile[rel] = (stats.droppedByFile[rel] || 0) + 1;
    }
    out.push(...chosen);
  }

  fs.writeFileSync(file, out.join("\n"));
  stats.files++;
  return true;
}

for (const file of walk(root)) resolveFile(file);

const removedMarkers = [];
for (const file of walk(root)) {
  const text = fs.readFileSync(file, "utf8");
  if (/^(<<<<<<<|>>>>>>>|\|\|\|\|\|\|\|) /m.test(text)) {
    removedMarkers.push(path.relative(root, file));
  }
}

const report = {
  root,
  ...stats,
  droppedFiles: Object.entries(stats.droppedByFile)
    .sort((a, b) => b[1] - a[1])
    .map(([file, count]) => ({ file, count })),
  unresolvedMarkers: removedMarkers,
};
fs.mkdirSync(path.dirname(reportPath), { recursive: true });
fs.writeFileSync(reportPath, `${JSON.stringify(report, null, 2)}\n`);

console.log(JSON.stringify({
  files: stats.files,
  blocks: stats.blocks,
  importUnions: stats.importUnions,
  keptOurs: stats.keptOurs,
  keptTheirs: stats.keptTheirs,
  restoredUpstream: stats.restoredUpstream,
  dropped: stats.dropped,
  unresolvedMarkers: removedMarkers.length,
  report: reportPath,
}, null, 2));
if (removedMarkers.length) process.exitCode = 1;
