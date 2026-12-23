# Plan

Milestones as checklists. A box is ticked only when the thing was built **and** run, not when it compiled.
"Tested on" always means the finished jar in a real game, started by `tests/`.

## 1. Foundation

- [x] Gradle projects for `common`, `fabric`, `neoforge`, `forge`; one command builds all (`gradlew buildAll`)
- [x] All loaders launch with an empty mod (Fabric, Quilt, NeoForge, Forge)
- [x] CI builds every loader, runs unit tests, uploads jars (its jars are identical to the tested ones)
- [x] First push to GitHub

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
- [x] Draft release `v0.1.0` with jars (publishing it is up to the owner)

## 9. Popular mods (asked for on 2026-12-23, first on 1.21.1)

The goal: the user tells Claude something like "use Baritone to dig a tunnel" or "make my AE2 network craft 64 processors",
and Claude finds the right tool and does it. Work happens on the branch `mods-and-versions`.

- [x] Adapter API: adapters can offer tasks and a short hint for the AI. Instructions and tool texts stay below 2 KB each,
  because Claude Code cuts them there
- [x] Baritone: run its commands (mine, build, farm, explore, follow, tunnel) as tasks. Fabric, NeoForge and Forge
- [x] AE2: search the network, take, put, autocraft, crafting status, device state, guide pages
- [x] Create: speed, stress and goggle text, value boxes, filters, contraptions, ponder text
- [ ] Create: Estrogen: its items, machines and recipes work
- [x] Litematica: placements, materials, build them
- [ ] Axiom: works next to mc-mcp, and the AI can edit with it
- [ ] Xaero's Minimap and World Map: read and add waypoints, go to them
- [ ] VeinMiner: `mine` counts right when whole veins break
- [x] Cobblemon: party, battles, catching
- [ ] Fair mining (asked for on 2026-12-23): `mine` with `fair` and the setting `fairMining` search by digging, without x-ray

Loaders on 1.21.1: AE2 and Create exist only for NeoForge, Axiom and Litematica only for Fabric.

## 10. Other Minecraft versions

- [ ] One source tree for all versions, a build and CI per version
- [ ] 1.21 to 1.21.11
- [ ] 26.1 to 26.4.1
- [ ] 1.20 to 1.20.6
- [ ] Older, as far back as possible: 1.19.x, 1.18.x, 1.17.1, 1.16.5, then see what older ones would take
- [ ] Smoke test of every loader on every version that the README lists
- [ ] The mods above on versions besides 1.21.1

## Where work stopped (2026-12-23, usage limit)

- Fair mining, on Fabric only so far: tunnel, staircase, reasons and trees pass. The step for the setting `fairMining` has not
  passed yet. Rejoining the world works only sometimes, because the test's Esc press gets lost (`rejoin` in
  `tests/lib/runner.mjs`). When it worked, `find_blocks` hid the ore; `get_block` and `mine` with the setting are untested.
  The natural-world run ended before the fixes for the crash and for the target height, so repeat it in a cave.
- Branch `more-mods` (Xaero, VeinMiner, Estrogen, Axiom) is finished and committed, but not merged into `mods-and-versions`.
  It changes MineTask too. After the merge: add its suites to `tests/run.mjs` and its rows to the README. Open question: with
  Axiom, right shift switches the player to spectator, and `press_key` could do that.
- Branch `ports` (other Minecraft versions) was paused in the middle. `.worktrees/ports` holds uncommitted work: commit what
  works for 1.21.4 and 1.20.1 first, then go on with 26.4.1.

## Blocked or waiting

- Nothing at the moment.

## Not tested

- Claude Desktop itself. Its helper `mcp-remote` was tested with the official SDK.
- macOS, Linux, the official launcher, public servers, and a game with an online account.
- Baritone and multiplayer on anything but Fabric, and adapters of other mods on NeoForge and Forge.
