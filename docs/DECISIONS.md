# Decisions

Significant choices, why they were made, and what was checked. Newest sections go at the bottom.

## Build

### Versions (checked 2026-12-23)

| Thing | Version | Why |
| --- | --- | --- |
| Gradle | 9.5.1 | The only 9.x line that suits every plugin below on JDK 21 (see next row) |
| Fabric Loom | 1.17.21, plugin `net.fabricmc.fabric-loom-remap` | 1.18 and later need Java 25 to run Gradle. 1.17 needs Gradle 9.5 or later |
| ModDevGradle | 2.0.151 | NeoForge's current plugin. Also gives `common` a plain, loader-free Minecraft |
| ForgeGradle | 7.0.42 | What the official Forge 1.21.1 starter kit uses. ForgeGradle 6 doesn't support Gradle 9 |
| Fabric Loader / API | 0.20.1 / 0.116.19+1.21.1 | Latest for 1.21.1 |
| NeoForge | 21.1.268 | Latest for 1.21.1 |
| Forge | 52.1.22 | Latest and recommended for 1.21.1 |

### Loader modules compile the common sources

`common` is compiled on its own against plain Minecraft, so a loader class can't slip in, and that is
where the unit tests run. Each loader module then compiles the same sources again against its own patched
Minecraft. The jars need no Architectury API and no nested jars.

### Mixins and accessors instead of access wideners

Fabric, NeoForge and Forge each have a different file format for widening access. Mixin accessors work the
same on all of them, so there is one mechanism to maintain, in `common/.../mixin`.

## MCP server

### Protocol versions

The current specification is **2026-07-28**. It removed the `initialize` handshake and sessions: every
request carries its own version and capabilities. Many clients still speak the older protocol, so the
server handles both on the same endpoint, which the specification calls "dual-era":

- `2026-07-28`: stateless, with `server/discover`, the required `Mcp-Method` / `Mcp-Name` headers, and
  header-to-body validation.
- `2025-11-25` and `2025-06-18`: the `initialize` handshake. Session IDs are optional in those versions, and
  this server doesn't issue any.

`2025-03-26` is not offered because it requires JSON-RPC batches, which later versions removed.

### Transport: the JDK's HTTP server and Minecraft's Gson

No libraries are shaded. `jdk.httpserver` was confirmed in the manifests of the Java 21 runtime that the
official launcher downloads (`java-runtime-delta`, on Windows, Linux and macOS arm64).

### Plain JSON responses, no streams

The specification lets a server answer any request with a single JSON object. Long actions return a task ID
after a short wait, so nothing needs a stream. The tool list is fixed once the game has started, so
`listChanged` isn't advertised and `subscriptions/listen` isn't needed.
