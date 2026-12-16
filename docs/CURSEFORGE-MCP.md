# Blockbuster MCP

Let an AI assistant play along. Blockbuster MCP starts a small server inside Minecraft that speaks the Model Context Protocol, so tools like Claude can look at your game and control it while you work.

It was built for [Blockbuster](https://github.com/mchorse/blockbuster) but does not need it. Without Blockbuster you still get all the game tools.

## What the assistant can do

**In any world**
- Run commands (with a permission level you choose) and read the result
- See who is online: position, health, game mode, held items
- Check the game state: versions, loaded mods, tick time, open screen

**On the client**
- Take a screenshot of what you see
- Open or create a singleplayer world and leave it again
- Press keys, type text, click in menus and hold mouse buttons

**With Blockbuster installed**
- List, read and edit scenes, recordings and custom model files
- Start and stop scenes, record actions, play them back
- Read item and block NBT

## Connecting

The server listens on your own computer only: `http://127.0.0.1:25585/mcp`

Claude Code:

```
claude mcp add --transport http minecraft http://127.0.0.1:25585/mcp
```

Other MCP clients that support HTTP work the same way. Clients that only speak stdio can use the `mcp-remote` bridge.

## Settings

A config file is created on first start. You can change the port, set a password (bearer token), turn command running off, pick the permission level and add commands that are always refused. `stop`, `op`, `ban`, `whitelist` and a few more are blocked by default.

## Good to know

- Nothing leaves your computer. There is no account and no telemetry.
- Keep the address on `127.0.0.1`. The server has no encryption, so do not expose it to a network.
- Built for Minecraft 1.21.1 on NeoForge, with a Fabric build for 1.20.4.
- Tested in singleplayer. Dedicated servers and multiplayer have not been tested.

## License

GPL-3.0.
