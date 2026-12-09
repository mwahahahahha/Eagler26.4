# Minecraft 26.4 migration record

This file records what was actually executed against Mojang's real 26.4 client,
with measured numbers. It is not a plan.

## Status

| Item | State |
| --- | --- |
| Original 26.2 workspace | Cloned from the public mirror (the `CynTheSolveroftheabsolutefabric` URL returns 404 to anonymous access) |
| Minecraft 26.4 source | Official client jar downloaded from Mojang, SHA1 verified, decompiled locally |
| Vanilla 26.2 → 26.4 comparison | Done: 809 added, 328 removed, 2,982 modified files |
| Eaglercraft delta extraction | Done: 90 additions, 572 modifications, 3 deletions |
| Delta re-applied to 26.4 | Done: 3-way merge, 354 conflicts in 168 files, 0 tool failures |
| 26.4 tree installed as the default source | **No.** The merged tree does not compile yet, so `game/src/main/java` stays on the verified 26.2 sources |
| 26.2 build after the changes | Verified: `:game:compileJava` succeeds on a 3.9 GiB machine (see `docs/BUILD.md`) |
| Browser renderer port | **Not implemented.** 26.4 moved the GPU types and moved shaders to SPIR-V via native shaderc (section 3.3). No browser-side GLSL-to-SPIR-V path exists in this workspace. |
| Playable 26.4 HTML | **Not produced.** No client of either version can be linked on this host: the JavaScript link is killed at 5.9 GiB and the Wasm link needs 8-12.5 GiB. |

The merged 26.4 tree is generated at `.mc-port-cache/26.4-port/game-java` and is
git-ignored on purpose: it contains 354 unresolved merge conflicts and Mojang
source that this repository is not licensed to redistribute.

## 1. Workspace provenance

- Requested URL: `https://github.com/CynTheSolveroftheabsolutefabric/Eaglercraft-26.2-Workspace`
- `git clone` of that URL prompts for credentials and the GitHub API returns 404
  for anonymous requests, so the repository is private or removed.
- Used instead: `https://github.com/kingjoeishere/Eaglercraft-26.2-Workspace.git`,
  commit `f73bff91f0f0840bc958c09ab536dbba1e146b2e`, "Generate Eaglercraft 26.2
  source project". It is the same workspace: same directory layout, same
  `receipt.json` tool id (`eaglercraft-26.2-java-cli`), same baseline count
  (7,055 Java files) and the same patch counts (add 90, modify 572, delete 3).
- `receipt.json` records the original patcher run: official client jar
  `2dc72797acbc1b63fc16a11c4ac393605f453754` (39,193,383 bytes), Vineflower
  1.12.0, flags `--log-level=warn -dgs=1 -rsy=1`, Java 17 for extraction, Java
  25 for compilation.

The workspace does not ship the patcher's audio kit (`sounds.epk`,
`music.epk`) or the source-patch bundle. It runs from `game/src/main/java`
(7,142 patched files) plus `source/` (the unpatched 26.2 decompile, 7,055
files). That `source/` tree is what makes an exact delta extraction possible.

## 2. How the 26.4 source was obtained

Legitimate, official, and reproducible:

1. `https://launchermeta.mojang.com/mc/game/version_manifest_v2.json` lists
   `26.4` as a release, published `2026-12-08T09:55:40Z`.
2. The version JSON for 26.4 gives
   `client.jar` = `4c2bf9e253762186ec9d85a4583ace96caa2a82e`
   (42,626,456 bytes) and `javaVersion.majorVersion = 25`.
3. The download is rejected unless SHA1 matches. It did match.
4. The jar is decompiled locally with Vineflower 1.12.0
   (`1dfcfe974395734fa467ce620661c7623d05ba83670de0529b1fbd63ff548b9d`),
   the same decompiler and flags the original 26.2 patcher used:
   `--log-level=warn -dgs=1 -rsy=1`, `LANG=C LC_ALL=C TZ=UTC`, JDK 25,
   `-Xmx2600m -Xss8m`.

Measured on this 3.9 GiB, 2-CPU machine:

| Metric | Value |
| --- | --- |
| Decompiled Java files | 7,536 |
| Wall time | 265.5 s |
| Peak RSS | 2,829 MiB |

No 26.2 file was renamed or reused as 26.4. Every 26.4 file came from the 26.4
jar.

Mojang's source is proprietary. The jar and the decompiled tree stay in the
ignored `.mc-port-cache/` directory and are never committed.

## 3. Vanilla 26.2 → 26.4 differences

| Item | 26.2 | 26.4 |
| --- | --- | --- |
| Java files | 7,055 | 7,536 |
| Protocol version | 776 | 778 |
| World version | 4903 | 5136 |
| Resource pack | 88.0 | 104.0 |
| Data pack | 107.1 | 129.0 |
| Build time | 2026-06-16 | 2026-12-08 |
| Asset index | 32 | 36 |

File-level result: **809 added, 328 removed, 2,982 modified**.

### 3.1 The renderer was replaced

26.4 does not adjust the 26.2 GPU layer. It replaces it.

Removed (328 files, 127 of them under `com/mojang`):

- `com.mojang.blaze3d.GpuFormat`, `PrimitiveTopology`, `IndexType`,
  `GpuDeviceLossException`, `GpuOutOfMemoryException`
- `com.mojang.blaze3d.buffers.GpuBuffer`, `GpuBufferSlice`, `GpuFence`
- `com.mojang.blaze3d.systems.CommandEncoder`, `CommandEncoderBackend`,
  `DeviceFeatures`, `DeviceInfo`, `DeviceLimits`
- `com.mojang.blaze3d.pipeline.BindGroupLayout`, `BlendEquation`,
  `BlendFunction`, `ColorTargetState`, `CompiledRenderPipeline`,
  `DepthStencilState`
- the whole `com.mojang.blaze3d.opengl`, `com.mojang.blaze3d.preprocessor`,
  `com.mojang.blaze3d.shaders` packages
- GLFW windowing: `GLX`, `GLFWErrorCapture`, `GLFWErrorScope`

Added:

- `com.mojang.blaze3d.pipeline.PipelineBuilder`, `PipelineCache`,
  `GlslCompiler`, `ShaderSource`
- `com.mojang.blaze3d.platform.SDLEventHandler`, `SdlDebug`
- `com.mojang.blaze3d.vertex.SectionBufferBuilder`, `PulledFormats`
- `com.mojang.blaze3d.buffers.DynamicGpuData`, `DynamicGpuDataStorage(Mapped|NonMapped)`

The classes were not deleted. They moved into a new package root,
`com.mojang.renderpearl`:

| 26.2 | 26.4 |
| --- | --- |
| `com.mojang.blaze3d.systems.GpuDevice` (class) | `com.mojang.renderpearl.api.device.GpuDevice` (interface) |
| `com.mojang.blaze3d.buffers.GpuBuffer` | `com.mojang.renderpearl.api.buffers.GpuBuffer` |
| `com.mojang.blaze3d.systems.CommandEncoder` | `com.mojang.renderpearl.api.commands.CommandEncoder` |
| `com.mojang.blaze3d.systems.GpuDeviceBackend` | `com.mojang.renderpearl.backend.api.GpuDeviceBackend` |
| `com.mojang.blaze3d.opengl.*` | `com.mojang.renderpearl.backend.opengl.*` |
| `com.mojang.blaze3d.pipeline.BindGroupLayout` etc. | `com.mojang.renderpearl.api.pipeline.*` |

So the move itself is mechanical. The shader path is not; see 3.3.

### 3.3 Shaders now go through SPIR-V, compiled by shaderc

This is the decisive change for Eaglercraft.

- `com.mojang.blaze3d.pipeline.PipelineBuilder` compiles every
  `RenderPipeline`'s GLSL with `GlslCompiler.compileToSpv(...)`, uploads the
  result with `GpuDevice.createSpvModule(...)`, then reflects the SPIR-V
  interface variables to build vertex bindings.
- `GlslCompiler` calls `org.lwjgl.util.shaderc.Shaderc` - a **native** shaderc
  library loaded through LWJGL/JNI.
- WebGL2 accepts GLSL ES 3.00 sources, not SPIR-V. A browser has no shaderc, and
  TeaVM cannot load a native LWJGL library.

A browser backend therefore needs one of these, none of which is a rename:

1. **Build-time SPIR-V plus a SPIR-V-to-GLSL ES translator.** Compile every
   shader and define-variant offline, then translate at runtime with a pure-Java
   recompiler. Mojang's `renderpearl.backend.opengl.GlPipelineRecompiler` is a
   Java starting point, but the define matrix and the reflection step still need
   work.
2. **A Java or Wasm GLSL-to-SPIR-V front end** (for example a glslang build) on
   the TeaVM classpath. Large, and slow to compile at boot.
3. **A browser-specific pipeline path** that bypasses `PipelineBuilder` and
   compiles GLSL directly, while keeping the 26.4 draw and reflection contracts.

31 files in `platform-teavm` reference the moved GPU types today
(`WebGL2Backend/Device/RenderPass/CommandEncoder/Buffer`, `WebGPU*`,
`PlatformRuntime`). They must be reattached to `com.mojang.renderpearl.backend.api`
and given a shader path that works without shaderc.

### 3.2 Library changes (from Mojang's version JSON)

| Library | 26.2 | 26.4 |
| --- | --- | --- |
| LWJGL | 3.4.1 | 3.4.3-mojang (SDL, no GLFW/tinyfd) |
| DataFixerUpper | 10.0.21 | 11.0.22 |
| authlib | 9.0.75 | 13.0.85 |
| oshi | 6.9.0 | 7.7.2 (`oshi-core-ffm`) |
| netty | 4.2.15.Final | 4.2.19.Final |
| gson | 2.14.0 | 2.15.0 |
| guava | 33.6.0-jre | 33.8.0-jre |
| fastutil | 8.5.18 | 8.5.19 |
| JOML | 1.10.8 | 1.10.9 |
| jtracy | 1.0.37 | 1.14.42 |
| slf4j | 2.0.17 | 2.0.20 |
| jspecify | 1.0.0 | 1.0.1 |
| commons-codec / io / lang3 | 1.22 / 2.20 / 3.20 | 1.23 / 2.22 / 3.22 |

The standalone linkers look up dependency jars by exact version:
`build-server-fastutil-slice.js` and `link-server-standalone.js` use fastutil
`8.5.18`, and `link-web-target-standalone.js` filters netty `4.2.15.Final`. Both
strings must move to `8.5.19` / `4.2.19.Final` before a 26.4 link can run.

## 4. The Eaglercraft delta and its re-application

The delta is derived, never guessed:

- base: `source/` (26.2 vanilla decompile, 7,055 files)
- patched: `game/src/main/java` (26.2 + Eaglercraft, 7,142 files)
- result: **90 additions, 572 modifications, 3 deletions** (30,080 diff lines)

Those 572 files were re-applied to the 26.4 baseline with `git merge-file`
(three-way, `--diff3`, per file):

| Result | Count |
| --- | --- |
| Patched files whose upstream file did not change | 384 (exact copy) |
| Patched files that also changed upstream | 381 (real merge) |
| Patched files whose class 26.4 deleted | 20 |
| Merge conflicts | **354 hunks in 168 files** |
| Tool failures | 0 |
| Upstream classes deleted (delta files dropped) | 328 |

Conflict hotspots:

| Files | Conflicts |
| --- | --- |
| `net/minecraft/client/**` | 205 |
| `net/minecraft/world/**` | 51 |
| `net/minecraft/server/**` | 30 |
| `net/minecraft/util/**` | 26 |
| `net/minecraft/network/**` | 12 |
| `com/mojang/**` | 11 |
| `net/minecraft/core/**` | 6 |

Largest single files: `Minecraft.java` (19), `SectionRenderDispatcher.java` (13),
`PauseScreen.java` (9), `FriendsOverlayScreen.java` (9), `GameRenderer.java` (9),
`Options.java` (8), `CommandSuggestions.java` (8), `Window.java` (7).

A representative conflict, `com/mojang/blaze3d/vertex/PoseStack.java`:

- 26.4 added `rotate(Axis, float)` and `rotateDegrees(Axis, float)`.
- Eaglercraft added `rotateZYX(float, float, float)` with its own scratch state.
- Both touch the same method block. A person must decide whether `rotateZYX` is
  still needed and how it uses the new axis-based rotations.

These are semantic decisions about changed engine code, not whitespace noise.

## 5. What still blocks a working 26.4 client

1. **Browser renderer and shader path.** `platform-teavm` must implement
   `com.mojang.renderpearl.backend.api.GpuDeviceBackend` (the types moved, and
   `GpuDevice` became an interface) and supply a shader path that does not need
   native shaderc (section 3.3). The SDL window/event model replaces GLFW on the
   desktop side only, which Eaglercraft already replaces with DOM events.
2. **Resolve 354 conflicts** in 168 files, with the 26.4 side as the base and
   the Eaglercraft behaviour preserved.
3. **Repair call sites** for the 328 deleted and 20 vanished classes. A compile
   census is the right next step; the game module cannot be compiled against
   26.4 libraries until items 1 and 2 stop producing parse errors.
4. **Update the build dependency set** to the 26.4 table in section 3.2, and the
   fastutil version lookup in the server slice scripts.
5. **Regenerate the resource overlay.** `game/src/main/resources` is the 26.2
   overlay (19,515 files, asset index 32). 26.4 uses asset index 36 and resource
   pack 104.0, including the new blocks, mobs, sounds and language keys.
6. **Supply the audio archives.** This workspace has no `sounds.epk` or
   `music.epk`; the patcher's audio kit builds them. The single-file HTML path
   needs `sounds.epk` as an inline payload. The hosted web build can boot without
   it only because `deploy_wasm_web.sh` removes the `sounds.epk` entry from
   `eaglercraftXOpts.assetsURI`; a launcher that still lists a missing EPK aborts
   boot after three failed fetches.

## 6. Reproduce the migration

```sh
# 1. Official jar, SHA1-checked
node tools/mc-port/mc-port.mjs fetch 26.4

# 2. Local decompile with Vineflower 1.12.0 (about 4.5 min, 2.8 GiB peak)
node tools/mc-port/mc-port.mjs decompile 26.4

# 3. Numbers only: vanilla delta plus the Eaglercraft delta
node tools/mc-port/mc-port.mjs report --from 26.2 --to 26.4

# 4. Real three-way merge into a separate tree
node tools/mc-port/mc-port.mjs port --from 26.2 --to 26.4 \
  --output .mc-port-cache/26.4-port/game-java
```

The `port` command writes `port-26.2-to-26.4.json` with every conflicted file and
its conflict count. Merged files keep `<<<<<<<`/`=======`/`>>>>>>>` markers so no
side is silently lost. `--dry-run` merges into a scratch directory to count
conflicts and writes nothing into the output tree.

## 7. Recommended order for finishing the port

1. Rewrite `platform-teavm` WebGL2 against the 26.4 pipeline API (largest item).
2. Resolve conflicts by area, starting with `net/minecraft/client`.
3. Run the compile census and fix call sites until `:game:compileJava` is clean.
4. Regenerate assets and the overlay from the 26.4 asset index.
5. Link the three WasmGC images with `wasm-toolchain/` and test in Chromium.

Until steps 1-3 are done, `game/src/main/java` must stay on 26.2: replacing it
with the merged tree would turn a working build into a broken one and would not
produce a playable client.
