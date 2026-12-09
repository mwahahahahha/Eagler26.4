# 26.4 port status

Branch `port/26.4`. The `main` branch keeps the working 26.2 build.

## Applied

- The merged 26.4 Java tree is installed in `game/src/main/java`: 7,623 files,
  from the decompiled 26.4 client and the Eaglercraft delta.
- Every conflict is resolved. There are no conflict markers in the tree.
- `game/build.gradle.kts` uses the exact 26.4 library set from Mojang's 26.4
  version JSON: authlib 13.0.85, datafixerupper 11.0.22, netty 4.2.19.Final,
  fastutil 8.5.19, LWJGL 3.4.3-mojang, SDL instead of GLFW, and the matching
  gson, guava, commons, joml, jspecify, slf4j and jtracy versions.
- The compile target is Java 25, as 26.4 requires.

## How the conflicts were resolved

`tools/mc-port/resolve-conflicts.mjs` resolved 354 conflicts in 168 files:

| Outcome | Count |
| --- | --- |
| Import-only unions | 27 |
| Eaglercraft-only block kept (26.4 side empty) | 20 |
| 26.4 upstream block kept (including 31 upstream restorations) | 307 |
| Eaglercraft hunks dropped in favour of 26.4 | 276 |

The mix still did not parse, because a conflict can split a method body. The
168 conflicted files were then replaced with their pure 26.4 source. That tree
parses. Their Eaglercraft changes must be re-applied by hand.

`docs/port-26.4-resolution.json` lists the counts and the files with dropped
hunks.

## Compile state

`:game:compileJava` now reaches semantic analysis and stops with **595 errors
in 135 files** (previously it did not parse at all).

Largest groups:

| File | Errors |
| --- | --- |
| `net/minecraft/server/commands/LootCommand.java` | 20 |
| `net/lax1dude/eaglercraft/v1_8/mesh/MeshResultCodec.java` | 18 |
| `net/minecraft/util/datafix/DataFixers.java` | 16 |
| `net/lax1dude/eaglercraft/v1_8/sp/gui/RelaySettingsScreen.java` | 16 |
| `net/lax1dude/eaglercraft/v1_8/touch_gui/TouchControls26.java` | 14 |
| `net/lax1dude/eaglercraft/v1_8/mods/resources/EaglerModPackResources.java` | 14 |

Main error kinds: 218 `cannot find symbol`, 54 `method does not override`,
32 invalid method references. Two causes:

1. Eaglercraft code still calls 26.2 APIs that 26.4 changed or removed.
2. Vineflower produced a few generic-inference errors in 26.4 vanilla files.

Two decompiler artifacts were repaired by hand: `VecDeltaCodec.tryEncode`
and the uniform loop in `GlCommandEncoder`.

## Not done

- The 168 replaced files lost their Eaglercraft patches; they need a manual
  re-apply.
- 26.4 resources, data packs and the asset overlay are not installed.
- `platform-teavm` still targets the 26.2 GPU API. 26.4 builds shaders to
  SPIR-V with native shaderc, which a browser cannot run. The renderer needs
  the shader path described in `docs/MIGRATION-26.4.md` section 3.3.
- The tree is not pushed to a remote. The destination repository needs a
  runner-side transfer, as with the 26.2 import.
