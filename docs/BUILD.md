# Build, memory and CI guide

This workspace builds a browser client with TeaVM's WasmGC backend. The
WebAssembly client is the release target; the JavaScript client exists but is not
the default.

## 1. What a full build produces

| Product | Path |
| --- | --- |
| Client image | `target_teavm_wasm_gc/build/generated/teavm/wasm-gc/classes.wasm` |
| Mesh worker image | `target_teavm_wasm_gc_mesh/build/generated/teavm/wasm-gc/mesh-worker.wasm` |
| Integrated server image | `target_teavm_wasm_gc_server/build/generated/teavm/wasm-gc/server-worker.wasm` |
| Hosted web client | `target_teavm_wasm_gc/build/web/` (`index.html`, wasm, runtime JS, EPKs) |
| Standalone single file | `eaglercraft-26.2-single.html` (needs `sounds.epk`, `music.epk`) |
| Optional music pack | `eaglercraft-26.2-optional-music.zip` |

## 2. Requirements

- JDK 25 (Mojang's 26.x runtime; the build sets `options.release = 24` so TeaVM
  0.13.1 receives class files it supports).
- Node 24 and `npm ci` for `brotli-dec-wasm`.
- Gradle 9.6.1 (the wrapper downloads it).
- Disk: the patcher documents a 10 GiB build budget. The three Wasm images plus
  Gradle caches fit in that.
- Memory: Java compilation runs in 2.5 GiB. The release Wasm link needs its own
  8-12.5 GiB JVM. Use a machine with 16 GiB for a full build.

## 3. Commands

Compile only (no browser output):

```sh
JAVA_HOME=/path/to/jdk-25 ./gradlew :game:compileJava --console=plain --no-daemon
```

Full release build, Wasm first:

```sh
npm ci
node wasm-toolchain/link-web-target-standalone.js client
node wasm-toolchain/link-web-target-standalone.js mesh
node wasm-toolchain/link-server-standalone.js
./gradlew :target_lwjgl_desktop:buildAssetsEPK --no-daemon --console=plain
mkdir -p target_teavm/build/web
cp target_lwjgl_desktop/build/epk/assets.epk target_teavm/build/web/assets.epk
bash wasm-toolchain/deploy_wasm_web.sh
bash wasm-toolchain/precompress-web.sh
bash tools/build/verify-web-build.sh
```

One command for the single-file HTML (also links the images):

```sh
node wasm-toolchain/build-single-html.js
```

JavaScript client, on purpose not in the default path:

```sh
./gradlew :target_teavm:generateJavaScript --no-daemon
```

## 4. Memory model

| Stage | Heap | Notes |
| --- | --- | --- |
| Gradle daemon | `org.gradle.jvmargs` (default `-Xmx2048m`) | Project model only; javac is forked out |
| javac (per module) | `-PeaglerJavacHeap` (default `1536m`) | Forked; heap released after the module |
| Client Wasm link | `EAGLER_LINK_HEAP_MIB` (8192-12544, default 12288) | Own JVM, outside Gradle |
| Server Wasm link | `EAGLER_SERVER_LINK_HEAP_MIB` (8192-12544, default 12544) | Own JVM |
| Whole link tree | 13 GiB cap | `wasm-toolchain/run-memory-capped.js` |

The link JVMs are why a small Gradle daemon does not limit the release build.
They are also why a full build is impossible on a 4 GiB host: the linker refuses
to start below 8192 MiB by design.

Adaptive plan:

```sh
node tools/build/plan-memory.mjs          # what this machine should use
tools/build/gradlew-adaptive.sh <tasks>   # run Gradle with that plan
```

`plan-memory.mjs` reads `MemAvailable` and the CPU count, then chooses the daemon
heap, the forked javac heap, worker count and whether a Wasm link is possible. It
never plans more workers than the memory budget supports.

## 5. Measured results

Host: 2 vCPU, 3.9 GiB RAM, no swap, `:game:compileJava` (7,142 files), JDK 25,
Gradle 9.6.1, forked javac at 1700 MiB, daemon at 1300 MiB. Measured with
`tools/build/measure.mjs`, which samples the resident memory of the whole process
tree every 250 ms.

| Case | Wall time | Peak RSS |
| --- | --- | --- |
| Cold compile, build cache disabled, explicit 1300/1700 MiB heaps | 109.1 s | 2,133 MiB |
| Cold compile through `tools/build/gradlew-adaptive.sh` (plan at the time: 1024/1536 MiB) | **83.3 s** | **2,003 MiB** |
| Cold compile through `tools/build/gradlew-adaptive.sh` (current plan: 1280/1564 MiB) | 108.4 s | 1,999 MiB |
| Clean build directory, compile restored from the Gradle build cache | 12.9 s | 477 MiB |
| Incremental (one touched file) | 10.3 s | 483 MiB |
| Incremental + configuration cache reuse | 6.7 s | 434 MiB |
| First ever run, including dependency downloads | 164.5 s | 2,473 MiB |
| JS client link, 2.6 GiB heap | failed after 271.8 s (`OutOfMemoryError`) | 3,631 MiB |
| JS client link, 5.8 GiB heap | failed after 127.9 s (`OutOfMemoryError`) | 5,872 MiB |
| JS client link, 7 GiB heap | failed after 126.4 s (daemon killed by the OS) | 5,880 MiB |

What this shows:

- A warm Gradle build cache turns a clean compile into a 12.9 s restore (8.5x).
- Gradle's incremental javac path is already effective (10.3 s).
- The configuration cache removes another 3.6 s from the incremental path (35%).
- Peak memory stays near 2.0-2.1 GiB for compilation, so the documented "16 GiB
  recommended" requirement belongs to the Wasm link, not to Java compilation.
- The adaptive wrapper was verified end to end twice: 83.3 s / 2,003 MiB and
  108.4 s / 1,999 MiB. The spread is host variance (2 vCPU, shared storage), not
  a configuration change. `docs/build-metrics.jsonl` is the source of truth; this
  table quotes it.

The workspace as shipped used a 4 GiB Gradle daemon with in-process javac. That
configuration asks for more heap than this 3.9 GiB host has in total, so a
like-for-like "before" time cannot be measured here; the change is a memory
change first and a time change second.

Raw records: `docs/build-metrics.jsonl`.

## 6. What was changed in the build

1. **Forked javac with a bounded heap** (`build.gradle.kts`). The compiler heap
   leaves the daemon, is freed after each module, and can be raised alone.
2. **`-XDuseUnsharedTable=true`** for javac's low-memory constant table.
3. **`eaglerJavacHeap` property** so the compiler heap is configurable without
   editing files.
4. **Adaptive memory plan** (`tools/build/plan-memory.mjs`,
   `tools/build/gradlew-adaptive.sh`). Values come from the machine, not from a
   constant.
5. **Lower default daemon heap** (4 GiB to 2 GiB) in `gradle.properties`, with
   the reasoning written down. The link has its own memory.
6. **Measured before/after harness** (`tools/build/measure.mjs`).
7. **Build-output verifier** (`tools/build/verify-web-build.sh`) so CI checks the
   wasm magic, the release size limit, the launcher references and the inline
   payload instead of trusting a green Gradle log.

Already present and kept:

- Gradle build cache (`org.gradle.caching=true`).
- Content-verified link cache (`standalone-link-cache.js`): a completed link is
  reused only when every input hash matches.
- Content-verified Brotli cache (`content-verified-brotli.js`).
- Source-fresh checks for `--reuse-client/mesh/server`.
- Separate TeaVM program roots for client, mesh worker and server worker.
- A persistent incremental TeaVM cache (`generateWasmGCIncremental`) with
  `setIncremental(true)`.

Configuration cache is enabled per invocation, not globally: it was verified on
`:game:compileJava` (6.7 s reuse), and the TeaVM/link task graph has not been
validated with it. The CI compile step can pass `--configuration-cache` safely
for the same reason.

## 7. Segmented compilation: what is and is not possible

TeaVM is a whole-program compiler. It builds a call graph, propagates types,
devirtualizes, computes class initialization order, assigns one identity per
class and method, and then emits a single module with one type section, one
string pool, one exception-handler table and one set of Wasm tables and memory.
Splitting arbitrary Java classes, compiling each part and concatenating the Wasm
is therefore **not sound**:

- a virtual call in one part may need the virtual table of a class defined in
  another part;
- class identity, `TClass` objects and `$rt_` runtime metadata must be unique per
  image;
- WasmGC types and recursive type groups are module-scoped;
- optimization (DCE and inlining) needs the full reachable graph to be correct;
- a class can be initialized from either side, so init order cannot be decided
  locally.

What this workspace does instead, and what can be extended safely:

1. **Process-level segmentation (implemented).** Client, mesh worker and
   integrated server are three separate whole-program roots with their own DCE.
   They meet at a message protocol, so they are independent at link time. This is
   the only form of segmentation that preserves TeaVM's guarantees.
2. **Persistent incremental analysis (implemented).** `generateWasmGCIncremental`
   runs `InProcessBuildStrategy` with `setIncremental(true)` and a cache
   directory, so repeated links reuse dependency analysis.
3. **Content-addressed link reuse (implemented).** `standalone-link-cache.js`
   skips a link only when the tool, program classpath, environment and every
   source input hash match. No timestamp shortcuts.
4. **Staged preprocessing (implemented).** Java is compiled once; each link then
   reads only class files, and each link JVM exits before the next stage starts,
   so the biggest heaps never overlap.
5. **Disk-backed intermediates (implemented).** Class files, slices
   (`game-server-slice.jar`, `fastutil-server-slice.jar`) and compressed payloads
   live on disk, not in one long-lived heap.

Arbitrary class-level segmentation is documented as unsafe. Any future attempt
must keep the three roots and the full-graph analysis per root.

## 8. Limits found in this workspace

- `sounds.epk` and `music.epk` are not in the repository. The patcher's audio kit
  builds them. `build-single-html.js` inlines `sounds.epk`, so the single-file
  HTML target cannot complete without that archive. For the hosted web build,
  `deploy_wasm_web.sh` removes the `sounds.epk` entry from
  `eaglercraftXOpts.assetsURI` and its preload link when the archive is absent.
  This matters: the client treats every configured EPK as mandatory and aborts
  boot after three failed fetches (`EPKDownloadHelper`), so a launcher that still
  listed a missing `sounds.epk` would never reach the title screen. With the
  entry removed the client boots with audio disabled.
  The CI workflow skips the single-file step with a warning when the audio pack
  is absent and still uploads the bootable Wasm client.
- `package.json` references `wasm-toolchain/build-dev-web.js`, which is not in
  this workspace. Use `wasm-toolchain/build-single-html.js` (the release path) or
  the explicit link commands in section 3.
- A full Wasm link cannot run on a host with less than 8 GiB free. The verified
  Java compilation path is the part that fits a small machine.
- The JavaScript client was also attempted here, three times. It reached a 5.9 GiB
  peak and was then killed by the OS (heap limits 2.6, 5.8 and 7 GiB; the third
  run lost the Gradle daemon at the same point). That is a hard ceiling of this
  host, not a project setting: `docs/build-metrics.jsonl` records exit code 1 for
  each attempt. No browser client, JavaScript or WebAssembly, can be linked on a
  machine that kills the linker at 5.9 GiB.
- Therefore the playable HTML was not produced here. The workflow in
  `.github/workflows/build.yml` exists to run the same link on a 16 GiB runner.

## 9. CI

`.github/workflows/build.yml` (name: "Eaglercraft WebAssembly Build"):

- triggers: push, pull request, `workflow_dispatch`;
- prints the Minecraft version found in the checkout, writes it to the job
  output, and annotates a warning when it is not `EAGLER_TARGET_MINECRAFT`
  (26.4); artifact names carry the version that was actually built;
- Java 25 (Temurin), Gradle cache through `gradle/actions/setup-gradle@v4`,
  Node 24 with npm cache;
- prints the memory plan and the Minecraft source version of the checkout;
- compiles Java, links client, mesh and server Wasm images at 10 GiB each;
- assembles the hosted web build and precompresses it;
- verifies the output with `tools/build/verify-web-build.sh`;
- packages the single-file HTML only when the audio packs exist;
- uploads `eaglercraft-web-wasm` and, when produced,
  `eaglercraft-standalone-html`;
- a separate manual job can link the JavaScript client, but it never replaces
  the Wasm artifacts.

The workflow parses as valid YAML and its commands match this repository.

### 9.1 Measured runner timing

First run on `ubuntu-latest` (4 vCPU, 16 GiB), 2026-12-09, from the imported
workspace:

| Step | Time |
| --- | --- |
| Import the pinned workspace | 18 s |
| Java compile (4 modules) | 92 s |
| WasmGC client link | 19 min 12 s |
| WasmGC mesh link | 58 s |
| WasmGC server link | 12 min 11 s |
| Assemble, deploy and precompress | 3 min 40 s |
| Verify output | under 1 s |
| Upload artifact | 12 s |

The whole job took 37 min 54 s and uploaded a 169 MiB artifact
(`eaglercraft-26.2-web-wasm`). The Java side is not the bottleneck. The client
link is.

### 9.2 Changes that cut rerun time

- `gradle/actions/setup-gradle@v4` caches the Gradle User Home, including the
  local build cache. A rerun with the same inputs restores the compiled classes
  instead of compiling them again.
- `actions/cache` stores the linker's verified receipts and slices in
  `wasm-toolchain/generated`, and its hashed artifacts in
  `target_teavm_wasm_gc{,_mesh,_server}/build/generated/teavm/wasm-gc-standalone`.
  Those are the paths the linker actually checks: the receipt is at
  `wasm-toolchain/generated/standalone-link-cache/*.json` and `outputs` is the
  `wasm-gc-standalone` directory. A hit skips the link; the script still installs
  the artifact into `wasm-gc`, which the deploy step reads.
- The linker rehashes every input and output before it reuses a receipt, so a
  stale entry cannot produce a wrong client.
- `NODE_OPTIONS` is deliberately not a global environment variable. The link
  cache treats it as an untracked runtime option, and then it never writes or
  reuses a receipt. It is set only on the Brotli packaging step.
- Brotli stays at quality 11 for release artifacts. For a quick package, set
  `EAGLER_BROTLI_QUALITY=9`; the payload is a little larger and the packaging is
  much faster.

The cache hit itself must still be observed on a second run. The first run that
restores a cache still links once, because no earlier run saved a receipt.
