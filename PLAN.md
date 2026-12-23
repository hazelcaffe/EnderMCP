# Plan

Milestones as checklists. A box is ticked only when the thing was built **and** run, not when it compiled.
"Tested on" always means the finished jar in a real game, started by `tests/`.

## 1. Foundation

- [x] Gradle projects for `common`, `fabric`, `neoforge`, `forge`; one command builds all (`gradlew buildAll`)
- [x] All loaders launch with an empty mod (Fabric, Quilt, NeoForge, Forge)
- [ ] CI builds every loader, runs unit tests, uploads jars
- [ ] First push to GitHub

## 2. Server

- [x] MCP protocol layer, both protocol generations, with unit tests
- [x] HTTP transport: loopback only, token, Origin and Host checks, size cap, with unit tests
- [x] Client-thread queue with timeouts
- [x] `get_status`, `get_inventory`
- [x] `run_command` with allowlist and on-screen approval
- [x] Panic key and HUD indicator
- [x] Verified with official MCP client SDKs, in game, on all four loaders

## 3. Seeing

- [x] See: `get_block`, `find_blocks`, `get_entities`, `look_at_target`, `get_recent_chat`, `screenshot`
- [x] Look up: `list_mods`, `search_registry`, `get_item_info`, `find_recipes`

## 4. Tasks and movement

- [x] Task system: one controller at a time, progress, final reasons, clean end on death, disconnect, dimension change
- [x] Pathfinder with unit tests: walk, jump, fall, swim, ladders, doors, hazards, optional dig and pillar
- [x] `goto`, `mine`, `collect_items`, `task_status`, `cancel_task`, `stop_everything`
- [x] Works while the window isn't focused
- [x] Optional Baritone backend (run on Fabric only)

## 5. Playing

- [x] Act: `follow`, `look_at`, `place_block`, `use_item`, `interact_block`, `interact_entity`, `attack`, `equip`, `drop_item`, `eat`, `craft`, `smelt`, `sleep`
- [x] Screens: `read_screen`, `click_slot`, `move_items`, `click_button`, `type_text`, `press_key`, `click_at`, `close_screen`
- [x] `send_chat`

## 6. Mod support

- [x] Adapter API with documentation and a compiling example
- [x] One real adapter: JEI, on Fabric, NeoForge and Forge
- [x] Content mod test: find, mine or place a modded block, read a modded screen

## 7. All loaders

- [x] Automated scenarios 1 to 8 (on all four loaders)
- [x] Natural world, from an empty inventory to an iron bucket, on all four loaders
- [x] Played by hand in Prism Launcher with Fabric, following the README
- [x] Smoke test on Fabric, Quilt, NeoForge, Forge
- [x] Screenshots checked by eye: HUD, approval prompt, click coordinates

## 8. Release

- [x] Skeptical review of the whole codebase, findings fixed
- [x] README, `docs/ADAPTERS.md`
- [ ] Draft release `v0.1.0` with jars

## Blocked or waiting

- **GitHub login** (2026-12-23): `gh auth login` was started several times but not finished in the browser. Nothing is pushed
  yet. Once `gh auth status` shows a login: check whether `hazelcaffle/mc-mcp` exists (create it as private if not, build on
  it if it has content), push `main`, wait for CI, then create the draft release `v0.1.0` with the jars in `build/release`.

## Not tested

- Claude Desktop itself. Its helper `mcp-remote` was tested with the official SDK.
- macOS, Linux, the official launcher, public servers, and a game with an online account.
- Baritone and multiplayer on anything but Fabric, and adapters of other mods on NeoForge and Forge.
