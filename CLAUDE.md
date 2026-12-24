# EnderMCP

A client-side Minecraft 1.21.1 mod with an MCP server inside. One code base for Fabric, Quilt, NeoForge and Forge.
Read `PLAN.md` for what is done and what is left, and `docs/DECISIONS.md` before changing a design.

## Build and test

Needs JDK 21. Gradle fetches a Java 25 for ForgeGradle's own tools if there is none.

- `./gradlew buildAll`: unit tests, all loaders, jars in `build/release`, the example mod in `build/test-mods`
- `./gradlew :common:test`: unit tests only
- `cd tests && npm ci && node run.mjs [loaders|all] [suites|all]`: in-game tests with the jars from `build/release`, so run
  `buildAll` first. `node run.mjs fabric server` is one suite, `mine+screen` shares a game, a comma starts another one.
  `nature` plays a natural world, the others use superflat test areas.
  `ONLY=regex` picks single steps, `-v` shows more. It needs Windows and a desktop, because the player's keys and mouse
  are window messages. Installs and downloads go to `.mc-test/`, screenshots and logs to `tests/results/`.
- `node tests/call.mjs` calls one tool of a running game.

Say that something works on a loader only after running it there.

## Website

`node tools/site.mjs` makes it in `build/site` from `site/`. When a Minecraft version and loader passed in the game, add it to
`versions/tested.json` and run it: the download index and the table in the README come from there.

## Release

Raise `mod_version` in `gradle.properties`, write its section in `CHANGELOG.md`, merge into `main`, then start the `Release`
workflow (`gh workflow run release.yml`) or push a tag such as `v0.2.0`. It builds the jars and makes a draft. Only the owner
publishes it.

## Layout

- `common/`: nearly everything, compiled against plain Minecraft. Each loader compiles the same sources again.
  - `mcp/` protocol and HTTP, no Minecraft classes. `safety/` token, allowlists, approval, AiScope. `tool/` tool registry
    and arguments. `tools/` the tools themselves
  - `task/` long actions and `PlayerControl`, which runs one at a time. `act/` walking, aiming, digging, clicking.
    `path/` the pathfinder, no Minecraft client classes
  - `game/` reading the game, screens, screenshots, input. `mixin/` all version-specific hooks. `gui/` HUD and prompt
  - `api/` public API for other mods. `adapter/` runs adapters, and holds the JEI one. Those for other mods are in `compat/`
- `fabric/`, `neoforge/`, `forge/`: entry point, events, key bindings, `Platform`. Quilt uses the Fabric jar
- `example/`: the mod from `docs/ADAPTERS.md`, plus a deliberately broken one for tests

Versions are in `gradle.properties`. Code that depends on the Minecraft version is mostly in `mixin/`, `game/` and `act/`.

## Rules

- HTTP threads never touch the game. Use `ToolContext.onClient`. Nothing on the client thread may block or take more than
  a few milliseconds: slice long work over ticks.
- Tasks ask `Controls` for keys on every tick. Never press the game's own key bindings.
- Clicks go through Minecraft's crosshair and slot methods. No direct packets.
- Text that players or servers can write goes through `Json.untrusted` into a field ending in `_untrusted`.
- No tool may change the config, the allowlists or the pause state, read files, or show the token.
- Errors say what went wrong and what to try next.
- Never commit Minecraft code or assets, other mods' jars or tokens.
