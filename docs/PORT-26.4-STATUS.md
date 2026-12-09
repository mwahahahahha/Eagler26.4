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
- The 26.4 assets and data packs are not installed.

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
- `platform-teavm` still targets the 26.2 GPU API; 26.4 needs a browser
  GLSL to SPIR-V path (see `docs/MIGRATION-26.4.md`).
- The tree is not pushed to a remote. The destination repository needs a
  runner-side transfer, as with the 26.2 import.
