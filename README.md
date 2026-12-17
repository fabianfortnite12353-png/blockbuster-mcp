<p align="center"><img src="docs/images/banner.png" alt="Blockbuster MCP" width="720"></p>

# Blockbuster MCP

A small Minecraft mod that starts a [Model Context Protocol](https://modelcontextprotocol.io) server inside the game, so an AI assistant such as Claude can look at your world and control it while you play.

It was written for [Blockbuster](https://github.com/mchorse/blockbuster) but does not depend on it. Without Blockbuster you still get all the game tools; with it you also get the scene, recording and model tools.

| Folder | Loader | Minecraft | Java |
|---|---|---|---|
| `blockbuster-mcp` | NeoForge 21.1.x | 1.21.1 | 21 |
| `blockbuster-mcp-fabric-1.21.1` | Fabric Loader 0.16+ (no Fabric API needed) | 1.21.1 | 21 |
| `blockbuster-mcp-fabric` | Fabric Loader 0.15+ (no Fabric API needed) | 1.20.4 | 17 |

## Screenshots

Built, lit and populated entirely through `mc_run_command` in plain Minecraft 1.20.4 (Fabric, no other mods), photographed with `mc_screenshot`:

<p>
  <img src="docs/images/ingame-day.png" alt="A house built through MCP commands, day" width="49%">
  <img src="docs/images/ingame-night.png" alt="The same house at night" width="49%">
</p>

## How it works

<img src="docs/images/how-it-works.png" alt="AI assistant to Blockbuster MCP to Minecraft" width="720">

## Tools

<img src="docs/images/tools.png" alt="List of the 18 tools" width="560">

- **Game:** `mc_status`, `mc_run_command`, `mc_get_players`
- **Client:** `mc_open_world`, `mc_disconnect`, `mc_screenshot`, `mc_key`, `mc_type`, `mc_click`, `mc_mouse_hold`, `mc_run_client_command`
- **Blockbuster:** `bb_list`, `bb_scene`, `bb_action`, `bb_record`, `bb_model_read`, `bb_model_write`, `bb_nbt_read`

## Connecting

The server listens on `http://127.0.0.1:25585/mcp` (this computer only) once the game has started.

Claude Code:

```
claude mcp add --transport http --scope user minecraft http://127.0.0.1:25585/mcp
```

Any other MCP client with HTTP support works the same way. Clients that only speak stdio can use the `mcp-remote` bridge.

## Settings

| Setting | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Start the server |
| `bind_address` | `127.0.0.1` | Keep this on loopback, there is no TLS |
| `port` | `25585` | TCP port |
| `auth_token` | empty | If set, clients must send `Authorization: Bearer <token>` |
| `allow_commands` | `true` | Allow `mc_run_command` |
| `command_permission_level` | `2` | Permission level commands run with (0 to 4) |
| `blocked_commands` | `stop`, `op`, `ban`, `whitelist`, ... | First words that are always refused |
| `allow_file_writes` | `true` | Allow tools that write files |

NeoForge: `config/blockbuster_mcp-common.toml`. Fabric (both versions): `config/blockbuster_mcp.json`.

## Building

```
gradlew build                              # NeoForge jar in blockbuster-mcp/build/libs
cd blockbuster-mcp-fabric && gradlew build # Fabric 1.20.4 jar in blockbuster-mcp-fabric/build/libs
cd blockbuster-mcp-fabric-1.21.1 && gradlew build # Fabric 1.21.1 jar (run Gradle on JDK 21, set JAVA_HOME)
```

The protocol, HTTP server and tool plumbing live in `blockbuster-mcp` and are copied into the Fabric build, so there is one copy of that code.

## Status

Tested in singleplayer dev clients (NeoForge 1.21.1, Fabric 1.21.1 and Fabric 1.20.4) and inside the Modrinth app. Dedicated servers and multiplayer have not been tested.

Store texts and the icon are in `docs/`.

## License

GPL-3.0, see `LICENSE`.
