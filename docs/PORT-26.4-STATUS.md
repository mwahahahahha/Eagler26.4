# 26.4 port status

Branch `port/26.4`. The `main` branch keeps the working 26.2 build.

## Applied

- The merged 26.4 Java tree is installed in `game/src/main/java`: 7,623 files.
- Every conflict is resolved. There are no conflict markers.
- `game/build.gradle.kts` uses the exact 26.4 library set from Mojang's 26.4
  version JSON: authlib 13.0.85, datafixerupper 11.0.22, netty 4.2.19.Final,
  fastutil 8.5.19, LWJGL 3.4.3-mojang, SDL instead of GLFW.
- `gradle.properties` sets `eaglerJavaRelease=25`, so a plain
  `./gradlew :game:compileJava` resolves the 26.4 libraries.
- The 26.4 assets and data packs are installed (see the Assets section below).

## Conflicts

`tools/mc-port/resolve-conflicts.mjs` resolved 354 conflicts in 168 files, then
the 168 files were replaced with pure 26.4 source so the tree parses. Their
Eaglercraft changes are being re-applied by hand. The dropped hunks are listed
in `docs/port-26.4-resolution.json`; the replaced paths are in
`docs/port-26.4-replaced-files.txt`.

## Compile state

`:game:compileJava` passes: **BUILD SUCCESSFUL, 0 errors**.

| Area | Errors fixed |
| --- | --- |
| Vanilla 26.4 decompiler output (generics, `var` locals, codecs) | 98 |
| Eaglercraft seams and screens | 21 |
| `com.mojang.renderpearl` decompiler output | 10 |

Fixed in this pass:

- Eagler transport and touch seams in `Connection`, `MouseHandler`,
  `KeyMapping`, `MinecraftServer`, `IntegratedServer`, `ClientPacketListener`.
- The integrated-server host split (`IntegratedServer` has a `Minecraft`
  constructor and an `EaglerIntegratedServerHost` constructor).
- The mod resource pack and EPK pack on the 26.4 `PackResources` /
  `ResourcesSupplier` API, including the protected in-memory constructor on
  `FixedPathPackResources`.
- Skin and cape textures through `TextureResources` and
  `ExternalTextureProvider`, with release on cleanup.
- GUI screens on `GuiGraphicsExtractor` and `GuiPipeline.TEXTURED`.
- Lost `RecordCodecBuilder` type witnesses and decompiler casts.
- `MeshResultCodec` on the 26.4 packed section layout: face records plus baked
  vertex records, 4-argument `MeshData.DrawState`, `sortQuads(layer)`.
- `ModelTableCodec` version 4 with the 26.4 `MaterialInfo` fields, including
  `shadeDirectionOverride`.
- `SectionCompiler` now takes `BlockAndTintGetter`, so the mesh worker can
  compile from its snapshot region.
- Restored `Connection.sharesRegistryObjectsWithServer()`. Forced memory mode
  still does not imply registry sharing.
- Restored the Eagler saved-data VFS path in `SavedDataStorage`
  (`readTagFromStream`, VFS blob read/write, web datafix skip).
- Restored `SectionStorage.eaglerUnload`, the `onSectionUnload` hook and
  `PoiManager` override.
- Restored the web chunk sender in `PlayerChunkSender`
  (`sendInitialChunks`, ACK-clocked window, full-chunk burst),
  `ChunkMap.getFullChunkToSend` and the `PlayerList` login call.
- Restored the Eagler use-block action trace in
  `ServerGamePacketListenerImpl`.
- `SectionCopy.hasFluid` is cached at construction and recovers fluid-only
  sections whose header count is zero.
- `EnvironmentAttributeDebugRenderer.colorFromValue` rebuilt from the bytecode
  dump in the decompiled source.

## Not done

- **69 of the 168 replaced files still contain no Eagler code.** The largest
  are `Minecraft`, `LevelStorageSource`, `ServerLevel`, `Options`,
  `SectionRenderDispatcher`, `ServerStatsCounter`, `EditWorldScreen` and
  `GenerationChunkHolder`. Hosted VFS world storage, the world list, crash
  handling, key-mapping persistence, stats persistence and the worker mesh
  path are absent. This is the next pass.
- `MeshResultCodec.decodeToResults` and `SectionStorage.eaglerUnload` have no
  callers because the 26.4 replacement of `SectionRenderDispatcher` and
  `ChunkMap` dropped the worker and unload paths. The code is real but not yet
  wired.
- `EaglerCapedSkinWidget26` draws the body but not the cape: the 26.4
  `GuiGraphicsExtractor.skin` overload has no cape parameter.
- Relay publish uses `setWorldGameType`/`setWorldAllowCommands`, which write
  the saved world; the 26.2 guest-policy methods must be restored.
- The browser renderer now compiles against the 26.4 API and keeps shaders as
  GLSL text (see the result section below). `docs/MIGRATION-26.4.md` still
  describes the older SPIR-V plan.

## Browser (HTML) renderer port: measured state, December 9 2026

`:platform-teavm:compileJava` against 26.4 `:game` gives **855 errors in 39
files** (log: `/tmp/teavm-compile.log`, reproducer below). No error is a rename;
the causes are:

- The whole backend API moved from `com.mojang.blaze3d.systems` to
  `com.mojang.renderpearl.api.*` and `com.mojang.renderpearl.backend.api`.
  `GpuDevice` is now an interface. `GpuDeviceBackend.createSurface` and
  `createTexture` and `CommandEncoderBackend` all changed signatures.
- Every 26.4 host is a SPIR-V host. `PipelineBuilder` calls `GlslCompiler`,
  which calls native shaderc, then `GpuDevice.createSpvModule`. Reflection of
  SPIR-V drives the vertex bindings and the uniform bindings. The desktop GL
  backend recompiles SPIR-V to GLSL 330 with SPIRV-Cross (native `spvc`).
  `org.lwjgl.util.shaderc` and `org.lwjgl.util.spvc` do not exist in
  `platform-teavm`.
- The web entry classes use 26.2 base classes directly (`RenderPipeline`,
  `ShaderSource.getShader`, `GlslPreprocessor`, GLSL translation in
  `WebGL2ShaderTranslator`). None of that exists in 26.4.

### Result (December 9 2026): compile passes, plan adjusted

`:platform-teavm:compileJava :target_teavm:compileJava` now finishes with
`BUILD SUCCESSFUL`. The plan changed in one place: no SPIR-V to GLSL writer is
needed. The browser path keeps the GLSL text from end to end.

Implemented:

1. **Shader path: GLSL pass-through.** `com.mojang.blaze3d.pipeline.GlslCompiler`
   is shadowed. It resolves `#include`, applies the pipeline defines, evaluates
   `#ifdef`/`#if`/`#else`, drops desktop `#extension` lines, and returns the
   finished GLSL in a marker buffer (`0x4541474C`). `PipelineValidator` accepts
   that marker, and `SPIRVModule` reflects the GLSL (interface locations, uniform
   names) instead of parsing SPIR-V. `WebGL2Program` compiles the source through
   `WebGL2ShaderTranslator` (`#version 300 es`, precision qualifiers, varying
   locations removed).
2. **Backend.** Every `WebGL2*` class implements the 26.4
   `com.mojang.renderpearl.api.*` and `backend.api` interfaces. Uniforms bind by
   binding index, attributes use the pipeline's explicit locations, and
   baseVertex is folded into the attribute offsets.
3. **WebGPU.** The `internal/webgpu` tree and `WebGPUSelfTest` are removed from
   the module. `ClientMain` always installs `WebGL2Backend`.
4. **Shadows.** `com.mojang.renderpearl.backend.opengl.GlBackend` and
   `...backend.vulkan.VulkanBackend` keep SDL and Vulkan out of the TeaVM link.
   `com.mojang.blaze3d.pipeline.ShaderSource` keeps include text as a Java
   string.

Assets: `game/src/main/resources` now holds the 26.4 client assets and data
(11,843 asset files, 10,283 data files) taken from `client-26.4.jar`, the Eagler
asset tree, `pack.png`, `version.json`, and a 26.4 `pack.mcmeta` (format 104).
`assets/eagler` is unchanged.

Still open:

- The JS link (`:target_teavm:generateJavaScript`) was not run after this
  change. The earlier attempts died with `daemon disappeared` (OOM) at 7 GiB
  heap on a 7 GiB VM. The link needs more memory or a swap file.
- OIT pipelines use `subpassInput`, which WebGL2 cannot run; the backend skips
  input attachments. The default pipelines do not use them.

`assets.epk` for 26.4 is built and verified.
`:target_lwjgl_desktop:buildAssetsEPK` packed 22,123 files (16,082 kB) into a
5,517 kB archive and the packager round-tripped every entry with exact
membership and CRC32. The archive is at
`target_lwjgl_desktop/build/epk/assets.epk`. Copy it to
`target_teavm/build/web/assets.epk` before a browser run, or download the
`assets-epk` artifact from the `Assets EPK Build` workflow
(`.github/workflows/assets-epk.yml`).

## Wasm link result, December 9 2026

The `Eaglercraft WebAssembly Build` workflow run `48414334006` (commit
`878c4d508`) passed every step:

| Step | Result |
| --- | --- |
| Link WasmGC client | success |
| Link WasmGC mesh worker | success |
| Link WasmGC integrated server worker | success |
| Assemble hosted web build | success |
| Verify WebAssembly output | success |
| Upload WebAssembly web build | success |

The artifact `eaglercraft-26.2-web-wasm` is 196,544,895 bytes zipped. It holds
`index.html`, `classes.wasm` (110 MB), `mesh-worker.wasm`, `server-worker.wasm`,
`worker-bootstrap.js` and `assets.epk` (5.4 MB), with `.br` and `.gz` variants
and SHA-256 files.

I served the unzipped build with a local static server and opened it in the
cloud browser. Every file returned 200. The page made a 1280x960 canvas and
drew the Mojang splash screen. The console had no errors. The page did not
reach the main menu in the three minutes I watched, and I did not test input.

Still open:

- `SDLEvents.SDL_PollEvent` returns false, and no platform code feeds browser
  keyboard, mouse or wheel events. The client cannot take input yet.
- `TMac`, `TKeyAgreement`, `TKDF` and `THKDFParameterSpec` throw at runtime, so
  a login path that uses them will fail.
- The page title and the artifact name still say 26.2.

## Hosted test build (December 10 2026)

The current browser build is public at
`https://eaglercraft-26-4-browser-test-5c7c3y-preview.freebuff.site`. The host
limits one asset to 25 MiB, so `wasm-toolchain/make-site-bundle.py` splits
`classes.wasm` into five 24 MiB parts. The page loads the parts, joins them into
a blob and compiles the blob. A cloud-browser run fetched all five parts
(114,390,158 bytes), compiled the module, started the client and reached
"Initializing game".

Boot fixes under test in run `48449766746` (commit `9fb14d10b`):

- `FileChannel.open` now returns a real channel over the mounted TeaVM
  virtual filesystem (`java.nio.channels.VfsFileChannel`). 26.4 opens the
  server-pack download log with a `FileChannel`, so the old throwing stub
  stopped the client at "Initializing game".
- `Files.createDirectories` now accepts an already existing directory
  (`CreateDirectoriesInject`), so a second boot does not fail on `./downloads`.

Still open:

- Single-player world open still needs `FileChannel.tryLock` and the region-file
  channel surface.
- The channel class lives in the renamed compat package because TeaVM renames
  only classes inside the mapped hierarchy. A class outside it keeps raw compat
  names and does not link.

### Boot crash 3: stack overflow in the services path

The FileChannel fix works. The client loads the EPK, mounts the VFS and reaches
the `Minecraft` constructor. It then dies with
`RangeError: Maximum call stack size exceeded` right after
`MinecraftServicesDiscoveryService` logs the PROD environment and before
`Setting user`. The release module strips the wasm name section, so the stack
shows only `wasm-function[N]`. The next build keeps the name section
(`-PeaglerPerfDiagnostic=true`) to name the recursive methods.

### The stack overflow fix

The diagnostic module named the recursion:

`RetryableFetch$1.run` -> `FutureTask$RunnableAdapter.call` ->
`RetryableFetch$1.reschedule` -> `RetryableFetch$1.run` ...

Offline developer mode still called the network discovery service
(`MinecraftServicesDiscoveryService.create` with the services-key-set flag off).
The discovery fetch failed, `RetryableFetch` rescheduled it on a scheduled
executor, and the browser executor runs scheduled work inline, so the retry
recursed until the wasm stack overflowed. `Minecraft` now calls
`createOffline` when `offlineDeveloperMode` is set, which uses the offline
discovery supplier and never fetches.

### Boot crash 4: ArrayStoreException in RenderPipeline

After the services fix the client gets much further: `Setting user`, the WebGL2
backend, the window and the graphics device all succeed. It then dies during
`Initializing game` with `java.lang.ArrayStoreException` and fake frames. The
fake line numbers are wasm code offsets; mapping them through the name section
gives the real stack:

`RenderPipeline.<init>` <- `RenderPipeline.Builder.build` <-
`RenderPipelines.<clinit>` <- `RenderTypes.<clinit>` <- `Sheets.<clinit>` <-
`AtlasManager.<clinit>` <- `Minecraft.<init>`

Fastutil's `ReferenceArrayList(K[])` constructor copies a typed array
(`ColorTargetState[]`, `VertexFormat[]`) into a new `Object[]` with
`System.arraycopy`. TeaVM's `arraycopy` rejects a **null element** in a
mixed-type copy with `ArrayStoreException` (`Class.isInstance(null)` is
false). `RenderPipeline` and `Util.shuffledCopy` now pass
`Arrays.asList(array)`, so the copy is `Object[]` to `Object[]` and the
nulls are allowed.

### Boot crash 5: Reader.readAllAsString link-only stub

After the array fix the render pipeline static init and `AtlasManager`
complete. `loadCriticalShaders` then logs `Couldn't preload shader
minecraft:shaders/core/gui.vsh` and `UnsupportedOperationException: ...
java.io.Reader.readAllAsString() ... is a link-only stub`. TeaVM's classlib
lacks this newer Java method. A `ReaderInject` donor now implements it by
reading chars into a `StringBuilder`.

### Boot crash 6: PlatformInput update before init

The shader preload now succeeds, the surface is acquired, and the report
prints `Launched Version: 26.4-eagler`. The first frame then dies with
`Cannot read properties of null (reading 'devicePixelRatio')`:
`PlatformInput.update` runs from `WebGL2Surface.present` before
`initHooksHosted`, so its `win` field is null. `update` now calls
`initHooksHosted` once when the fields are missing, and the method returns
early when it is already attached.

### Singleplayer launch, resource packs and the single HTML

The 26.4 port had replaced `Minecraft.doWorldLoad` with the vanilla body. That
body spins the integrated server on a Java thread and connects over the
in-memory Netty channel. In the browser the server-join step never completes,
so the world stuck at "Loading terrain". The method is now the 26.2 Eagler
version again (commit `f73bff91f`): it shows the busy screen, starts the server
through `SingleplayerServerController26`, waits for `isWorldReady()`, and uses
the client bridge connection. `singleThreadMode` now wins over the Wasm-GC
worker default, so a page can run the server on its own thread.

Resource pack ZIPs unpack with `Files.newOutputStream`. `Files.write` did not
reach the IndexedDB store, so the folder held only its marker and the pack
scanner reported "Found non-pack entry".

Servers: an Eaglercraft 1.8 or 1.12 server cannot accept a Minecraft 26.4
client. The login now says which version the server runs, and a custom reject
with no text explains the usual cause.

`make-single-html.py` writes one HTML file. It gzips every game file, embeds
the base64 data, and inflates it with `DecompressionStream` before boot. A
fetch and XHR hook answer file requests from memory, so the page runs from
`file://`. The file has no server-worker image and runs the integrated server
on the page thread.
