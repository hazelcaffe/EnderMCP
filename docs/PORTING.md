# Other Minecraft versions

One set of sources builds every version. It is written for the default version (`default_minecraft` in `gradle.properties`,
1.21.1), which compiles it as it is. Every other version compiles a changed copy.

```
./gradlew buildAll -Pmc=1.20.1                   # all loaders of that version, jars in build/release/1.20.1
./gradlew :common:compileJava -Pmc=1.20.1 -Ploaders=fabric   # quick while porting
node tools/build-versions.mjs 1.20.1 1.21.4      # several, one after the other
ENDERMCP_MC=1.20.1 node tests/run.mjs fabric smoke+server+see   # play it
```

Build output of other versions is in `<module>/build/mc-<version>`, so changing between versions rebuilds nothing.

## How a version differs

From easy to merge to hard to merge, so prefer the first that works:

1. **`versions/<mc>.properties`**: Java, loaders, loader and library versions, pack format, accepted Minecraft versions, and the
   adapters from `compat/` that were ported to it (`adapters=`, none if it is missing). Leave out `jei_version` to build without
   the JEI adapter.
2. **Rename tables** `versions/renames-newer.txt` and `renames-older.txt`: sections such as `[MC >= 1.21.2]`, rules explained at the top
   of the file. Rules apply from top to bottom, and later ones see what earlier ones made. `@Name` is a class in the package `version`.
3. **Helper classes and replaced files** in `versions/src/<range>/<module>/java|resources/...`. Ranges are folders named `from-1.21.2`,
   `upto-1.20.4`, `1.21.2-1.21.4` or `1.20.1`. A file replaces the one with the same path, or is added. Only whole-word rules
   apply to these files. Two matching folders with the same file are an error.
4. **`//#if MC >= 1.21.2` ... `//#else` ... `//#endif`** in the common sources. Lines for other versions start with `//$$ `, so 1.21.1
   stays plain Java. Mostly for mixins.

The list in `endermcp.mixins.json` is made from the `@Mixin` classes that are left, so nothing has to be entered there.

## Adding a version

1. Copy the closest `versions/<mc>.properties` and change it. `world_version` in `version.json` of the client jar is `data_version`.
2. `:common:compileJava -Ploaders=fabric`, then work through the errors. A rule for a rename goes in the section of the version that
   made the change, not of the version being ported, so its neighbours profit.
3. `buildAll`, then the suites. Only list a version in `minecraft_accepts` when the jar was run on it. To test one jar on another
   patch version, add `versions/also/<mc>.properties` with `build=<version of the jar>` and the loader versions.
4. Adapters: add the mods to `tests/mods.lock.json` (`slug@mc-loader`), port them, then list them in `adapters=`.
   An adapter is built for the loaders that have all its mods in the lock file, so leaving one out is how to say that a
   mod has no version there. If the mod has another Modrinth name on a loader, name it in `compat/adapters.json`, as
   `"fabric": ["create-fabric"]` does. Differences in the mod's own API go into rename rules or `//#if` lines: files in
   `versions/src` can't replace those in `compat/`.

## Older Java

The sources use Java 21. If `java_version` is lower, `downgradeJar` rewrites the class files with JvmDowngrader, before
the jar gets its final names. Newer library methods are replaced by our own classes in `common/src/jdk/java`, and only those in use
go into the jar. The build fails with a list if one is missing, because it compares every call with that Java's own library. Name a
class after the package and class, `java.util.List` is `J_U_List`. Java 17 was tried in the game (1.20.1). Java 16 and 8 were not.

## Names at run time

- Fabric: Loom remaps up to 1.21.11. 26.1 and later have no obfuscation, so the plain jar is used.
- Forge up to 1.20.5 runs on SRG names. `forge/build.gradle` renames the jar and makes a refmap, and the `@Shadow` members of mixins need
  `mergeMixinMappings`. From 1.20.6 on nothing is renamed.

## What changed when

| Since | What |
|---|---|
| 1.20.2 | `RecipeHolder`, `ClientCommonPacketListenerImpl`, `renderBackground` with a mouse position |
| 1.20.3 | `AbstractSelectionList` is a widget with `getY`, recipes have a codec |
| 1.20.5 | Items have components instead of NBT, also in commands. Reach is an attribute. Java 21 |
| 1.21 | `ResourceLocation.fromNamespaceAndPath`, `DeltaTracker`, `CraftingInput`, options screens in their own package |
| 1.21.2 | The server no longer sends recipes: `ClientRecipes` asks the own server or reads Minecraft's data. `ClientInput`, registries' `getValue` |
| 1.21.5 | Texts in commands are plain data, not JSON in a string. Screenshots arrive some frames later |
| 1.21.6 | The GUI is collected first and drawn later. `GuiGraphics.pose()` is two-dimensional. Commands from links go through `sendUnattendedCommand`. Forge has one event bus per event, key mappings still on the mod bus until 1.21.8 |
| 1.21.9 | Rows of a list have their own height. `KeyEvent`, `MouseButtonEvent`, key categories are objects. `hasShiftDown` moved to `Minecraft` |
| 1.21.11 | Game rules have new names. `ResourceLocation` is `Identifier`, `Util` moved, `bedWorks` became an environment attribute |
| 26.1 | No obfuscation, Java 25, `GuiGraphicsExtractor`, `ContainerInput`, world clocks. A world keeps its generator, game rules, weather and clock in files of their own (`tests/lib/world.mjs`). Items have no components before a world loads |
| 26.2 | Screens belong to `mc.gui`. `ShareToLanScreen` became `MultiplayerOptionsScreen`, and `WorldOptionsScreen` in 26.3. Friends, whose screens belong to the player |
| 26.3 | Links are opened by `Blaze3D`. SDL instead of GLFW, also for the window that the tests look for: keys are SDL scancodes, mouse buttons count from 1, right is 3 |
| 26.4 | Every slot of a container screen is a widget and gets the clicks. Tooltips have a title and several texts, a fluid only names its bucket |

`versions/tested.json` lists the versions and loaders that were run in the game. Any other version with a file in `versions/` builds, but was never seen working.
Which version made the changes in between comes from Mojang's mappings and jars.

## Traps

- Since 26.3 (SDL) the window ignores posted input while it has no focus, which it never gets on the hidden desktop where the tests run. So the tests
  put SDL's own events into its queue, through a small Java agent (`tests/agent/SdlInput.java`). Everything after SDL is the same as with a real keyboard.
- Forge has Mixin 0.8.7, which knows no level above `JAVA_21`. `mixin_java` in `endermcp.base.gradle` takes care of it, and newer class files work.
- Names in mixins are strings, so a wrong one compiles and only fails when the game starts, or silently with `require = 0`. After porting, compare every
  `@Inject`, `@Invoker` and `@Accessor` with `javap -p -s` of the game's jar, types too. The ones in `ClientPacketListenerMixin` and `UtilOsMixin` are safety guards.
- Gradle needs Java 25 and fetches it by itself. Loom 1.18 and later can't run on less, and 1.17 can't read 26.4.1.
- ForgeGradle needs several minutes for the first setup of each version.
- NeoForge 1.20.x ships Gson 2.10, which has no `JsonObject.isEmpty()`. Use `size()`. The build does not notice.
- NeoForge before 1.20.4 has nothing for ModDevGradle, so `neoforge/build.gradle` compiles it against plain Minecraft and the classes in `neoforge_compile`.
  It reads `META-INF/mods.toml` with `mandatory`, 1.20.4 the same file with `type`, later ones `neoforge.mods.toml`.
- Early builds of old Forge, such as 49.0.2, only look for a mod constructor without arguments.
- After classes or assets move, delete the `build` folders: old files can stay in the jars of versions built before.
- `fabric.mod.json` must be valid JSON before the placeholders are filled in, because Loom reads it.
- JavaScript's `replace` turns `$$` into `$`, which breaks `//$$` lines when a script writes them.

## Adapters after 1.21.1

- An ID of a recipe is a `ResourceKey` since 1.21.2, and comparing it with a `ResourceLocation` compiles and is always false. The rename rule
  only fixes `.id()` of variables called `h`, `holder` or `recipe`.
- Litematica and MaLiLib take a `Path` instead of a `File` since their versions for 1.21.5.
- JEI for 1.21.4 to 26.2 can't tell what its recipe screen shows, nor the pages of its list. `jei_find_recipes`, `jei_show` and the
  item list work, and `read_screen` says that the recipe screen can't be read. JEI has no version for 1.21.3.
- Applied Energistics 2 only needed other names. NeoForge sends packets with `ClientPacketDistributor` there.
- Xaero's Minimap 26.6.6 crashes with NeoForge 26.4.1.4 and later when a world opens. EnderMCP has no part in the crash: Xaero's library lacks a method
  that NeoForge renamed (`PermissionNode.PermissionResolver`). It was tested with 26.4.1.3.
- The suites of these mods can share a game, except `axiom` with `xaero` before 1.21.9: both mods use right shift, and Minecraft gives a key to only one.

## Adapters that were not ported

- **Cobblemon 1.5.2 on 1.20.1**: the mod differs too much to only rename things. Running from a wild battle is not an
  action there: the Run button only says to walk away, so `cobblemon_battle_turn` would need walking of its own
  (`FleeAttemptActionResponse` doesn't exist). Also: `ClientBattle` has no `isPvW()` (ask the actors for `ActorType.WILD`),
  `CobblemonNetwork.sendToServer` and `Moves.getByName` are methods of the object (`INSTANCE`), `BattleChallengePacket` takes
  no battle format, the party is `getMyParty()`, and a Pokémon's full health is `getHp()`. The compiler stops at these; what
  behaves differently in a battle or at the starter screen was not looked at.
- **JEI 15 on 1.20.1**: `IJeiRuntime` has no `getGuiRuntime()`, the recipe screen has no `isOpen()`, pages, category or visible
  layouts, and the item list no page numbers (checked with 15.75.0.244). Reading JEI's screens would have to work another way.
