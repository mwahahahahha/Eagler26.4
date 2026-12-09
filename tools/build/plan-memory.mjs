#!/usr/bin/env node
"use strict";

/*
 * Print a build plan that fits the memory this machine actually has.
 *
 * The release WebAssembly link needs 8-12.5 GiB for its own JVM and is capped at
 * 13 GiB for the whole process tree, so it is only planned when enough memory
 * exists. Everything else (Gradle daemon, forked javac, worker count) scales
 * with MemAvailable, never with a hard-coded "16 GiB recommended".
 *
 * Usage:
 *   node tools/build/plan-memory.mjs            human-readable plan
 *   node tools/build/plan-memory.mjs --json     machine-readable plan
 *   node tools/build/plan-memory.mjs --shell    shell assignments
 */

import fs from "node:fs";
import os from "node:os";

const MIB = 1024 * 1024;

function clamp(value, minimum, maximum) {
  return Math.max(minimum, Math.min(maximum, value));
}

function memAvailableMiB() {
  try {
    const meminfo = fs.readFileSync("/proc/meminfo", "utf8");
    const match = /^MemAvailable:\s+(\d+)\s+kB$/m.exec(meminfo);
    if (match) return Math.floor(Number(match[1]) / 1024);
  } catch (_error) {
    // Not Linux: fall back to total memory, which is the conservative choice.
  }
  return Math.floor(os.totalmem() / MIB);
}

function diskFreeGiB(_dir) {
  // Deliberately not implemented with statfsSync: on some container filesystems
  // (overlay on a read-only compressed image) that call blocks for minutes.
  // The disk budget is reported by the build itself, and the CI workflow checks
  // the free space with df before it starts.
  return null;
}

const available = memAvailableMiB();
const cpus = os.cpus().length || 1;

// The linker itself rejects less than 8192 MiB, and a link at the floor leaves
// nothing for the OS. Only plan a link when the machine can host 10 GiB and keep
// 2.5 GiB for everything else.
const linkHeapMiB = available >= 12800 ? clamp(Math.round(available * 0.72), 10240, 12288) : null;
// 1280 MiB is the measured floor for Gradle's project model on this 12-module
// Kotlin-DSL build (the verified compile run used 1300 MiB).
let daemonMiB = clamp(Math.round(available * 0.22), 1280, 4096);
// javac needs a real floor here: the measured game compile (7,142 files) peaks at
// about 2.1 GiB of process memory and OOMs with a small heap. 1536 MiB is the
// smallest heap that has been shown to work, so the plan never goes below it.
let javacMiB = clamp(Math.round(available * 0.45), 1536, 4096);
// Keep at least 512 MiB for Node, the Gradle client and the OS on small hosts.
while (daemonMiB + javacMiB > available - 512 && javacMiB > 1536) javacMiB -= 128;
while (daemonMiB + javacMiB > available - 512 && daemonMiB > 1280) daemonMiB -= 128;
// Each concurrent module costs roughly 1.5-2.5 GiB while javac runs, and the
// TeaVM roots are the expensive ones. Never plan more workers than the memory
// budget supports, even if the CPU count is higher.
const workers = clamp(Math.floor(available / 2600), 1, cpus);
const parallel = workers > 1 && available >= 8192;
const freeDisk = diskFreeGiB(process.cwd());

const plan = {
  memAvailableMiB: available,
  cpus,
  daemonHeapMiB: daemonMiB,
  javacHeapMiB: javacMiB,
  workers,
  parallel,
  linkHeapMiB,
  diskFreeGiB: freeDisk === null ? null : Number(freeDisk.toFixed(1)),
  // The documented budget for a full HTML/IWA build is a 10 GiB build tree.
  diskOkForHtml: freeDisk === null ? true : freeDisk >= 10,
  linkPossible: linkHeapMiB !== null,
  gradleJvmArgs: `-Xmx${daemonMiB}m -Xss8m -XX:MaxMetaspaceSize=768m -XX:+UseG1GC`
};

const mode = process.argv[2];
if (mode === "--json") {
  process.stdout.write(`${JSON.stringify(plan, null, 2)}\n`);
} else if (mode === "--shell") {
  process.stdout.write(
    `EAGLER_DAEMON_HEAP_MIB=${plan.daemonHeapMiB}\n` +
      `EAGLER_JAVAC_HEAP_MIB=${plan.javacHeapMiB}\n` +
      `EAGLER_WORKERS=${plan.workers}\n` +
      `EAGLER_PARALLEL=${plan.parallel}\n` +
      `EAGLER_LINK_HEAP_MIB=${plan.linkHeapMiB ?? 0}\n`
  );
} else {
  const line = (label, value) => process.stdout.write(`  ${label.padEnd(22)}${value}\n`);
  process.stdout.write(`build memory plan (${available} MiB available, ${cpus} CPUs)\n`);
  line("Gradle daemon heap", `${plan.daemonHeapMiB} MiB`);
  line("forked javac heap", `${plan.javacHeapMiB} MiB`);
  line("Gradle workers", `${plan.workers}`);
  line("Gradle parallel", `${plan.parallel}`);
  line(
    "TeaVM link heap",
    plan.linkHeapMiB === null
      ? "not possible on this machine (needs >= 12.5 GiB available)"
      : `${plan.linkHeapMiB} MiB`
  );
  if (plan.diskFreeGiB !== null) {
    line("free disk", `${plan.diskFreeGiB} GiB${plan.diskOkForHtml ? "" : " (HTML build wants 10 GiB)"}`);
  }
  process.stdout.write(
    "\nRun the build with:\n" +
      `  tools/build/gradlew-adaptive.sh <tasks>\n` +
      "or set:\n" +
      `  -Dorg.gradle.jvmargs="${plan.gradleJvmArgs}" -PeaglerJavacHeap=${plan.javacHeapMiB}m --max-workers=${plan.workers}\n`
  );
}
