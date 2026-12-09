#!/usr/bin/env node
"use strict";

/*
 * Measure a build command: wall time, peak resident memory of the whole process
 * tree, and exit status. Results are printed and appended to
 * docs/build-metrics.jsonl so before/after numbers are evidence, not estimates.
 *
 * Usage:
 *   node tools/build/measure.mjs --label "26.2 game compile" -- ./gradlew :game:compileJava
 *   node tools/build/measure.mjs --label "wasm link" --log build.log -- npm run build:single
 */

import { spawn } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const argv = process.argv.slice(2);
let label = "build";
let logFile = null;
let separator = argv.indexOf("--");
if (separator < 0) {
  process.stderr.write("usage: measure.mjs --label NAME [--log FILE] -- <command> [args...]\n");
  process.exit(2);
}
for (let i = 0; i < separator; ++i) {
  if (argv[i] === "--label") label = argv[++i];
  else if (argv[i] === "--log") logFile = argv[++i];
  else {
    process.stderr.write(`unknown option: ${argv[i]}\n`);
    process.exit(2);
  }
}
const [command, ...args] = argv.slice(separator + 1);
if (!command) {
  process.stderr.write("no command given after --\n");
  process.exit(2);
}

function processTable() {
  const table = new Map();
  for (const entry of fs.readdirSync("/proc")) {
    if (!/^\d+$/.test(entry)) continue;
    try {
      const stat = fs.readFileSync(`/proc/${entry}/stat`, "utf8");
      const close = stat.lastIndexOf(")");
      const fields = stat.slice(close + 2).split(" ");
      table.set(Number(entry), {
        ppid: Number(fields[1]),
        rssBytes: Number(fields[21]) * 4096
      });
    } catch (_error) {
      // Short-lived processes disappear between readdir and read.
    }
  }
  return table;
}

function treeRssBytes(rootPid) {
  const table = processTable();
  const children = new Map();
  for (const [pid, info] of table) {
    if (!children.has(info.ppid)) children.set(info.ppid, []);
    children.get(info.ppid).push(pid);
  }
  let total = 0;
  const stack = [rootPid];
  while (stack.length) {
    const pid = stack.pop();
    const info = table.get(pid);
    if (info) total += info.rssBytes;
    stack.push(...(children.get(pid) || []));
  }
  return total;
}

const started = process.hrtime.bigint();
// Open synchronously: spawn() needs a real descriptor, not a stream whose fd is
// still null while the asynchronous open is pending.
const logFd = logFile ? fs.openSync(path.resolve(logFile), "w") : null;
const child = spawn(command, args, {
  stdio: logFd === null ? "inherit" : ["ignore", logFd, logFd],
  env: process.env
});
let peak = 0;
const sampler = setInterval(() => {
  const rss = treeRssBytes(child.pid);
  if (rss > peak) peak = rss;
}, 250);

child.on("exit", (code, signal) => {
  clearInterval(sampler);
  if (logFd !== null) fs.closeSync(logFd);
  const seconds = Number(process.hrtime.bigint() - started) / 1e9;
  const record = {
    label,
    command: [command, ...args].join(" "),
    exitCode: code,
    signal,
    elapsedSeconds: Number(seconds.toFixed(1)),
    peakRssMiB: Math.round(peak / (1024 * 1024)),
    recordedAt: new Date().toISOString(),
    memAvailableMiB: (() => {
      try {
        const match = /^MemAvailable:\s+(\d+) kB$/m.exec(fs.readFileSync("/proc/meminfo", "utf8"));
        return match ? Math.floor(Number(match[1]) / 1024) : null;
      } catch (_error) {
        return null;
      }
    })()
  };
  process.stdout.write(
    `\n[measure] ${label}: exit=${record.exitCode} elapsed=${record.elapsedSeconds}s ` +
      `peak_rss=${record.peakRssMiB} MiB\n`
  );
  const metricsDir = path.resolve("docs");
  fs.mkdirSync(metricsDir, { recursive: true });
  fs.appendFileSync(path.join(metricsDir, "build-metrics.jsonl"), `${JSON.stringify(record)}\n`);
  process.exit(code === null ? 1 : code);
});
