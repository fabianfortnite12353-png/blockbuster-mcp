package mchorse.blockbuster.mcp.tools;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import mchorse.blockbuster.mcp.GameThread;
import mchorse.blockbuster.mcp.McpConfig;
import mchorse.blockbuster.mcp.McpRuntime;
import mchorse.blockbuster.mcp.Schema;
import mchorse.blockbuster.mcp.Tool;
import mchorse.blockbuster.mcp.ToolResult;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.loader.api.FabricLoader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Game-wide tools that only need vanilla and Fabric loader API. */
public final class CoreTools
{
    private static final com.google.gson.Gson PRETTY = new GsonBuilder().setPrettyPrinting().create();

    private CoreTools()
    {}

    public static List<Tool> create()
    {
        List<Tool> tools = new ArrayList<>();

        tools.add(new Tool("mc_status",
            "Overview of the running game: Minecraft/loader/Blockbuster versions, physical side, whether a world is running, "
                + "players, dimensions, tick time and (on the client) the open screen.",
            Schema.object().build(), args -> ToolResult.text(PRETTY.toJson(status()))));

        tools.add(new Tool("mc_run_command",
            "Run a Minecraft command on the server (leading '/' optional) and return its output. Optionally run it as a player so "
                + "@s, relative coordinates and Blockbuster commands act on that player. Subject to the mod's permission level and "
                + "blocked-command list. Examples: 'time set day', 'scene play intro', 'action record Steve walk', 'record info walk'.",
            Schema.object()
                .string("command", "The command, with or without leading slash.", true)
                .string("player", "Run as this online player (name). Default: the server console.", false)
                .build(),
            args -> runCommand(McpRuntime.requireString(args, "command"), McpRuntime.optString(args, "player"))));

        tools.add(new Tool("mc_get_players",
            "Details of all online players: position, rotation, dimension, game mode, health, food and held items.",
            Schema.object().build(), args -> ToolResult.text(PRETTY.toJson(GameThread.onServer(CoreTools::players)))));

        return tools;
    }

    /* mc_status */

    private static JsonObject status() throws Exception
    {
        JsonObject o = new JsonObject();

        o.addProperty("minecraft", SharedConstants.getCurrentVersion().getName());
        o.addProperty("side", FabricLoader.getInstance().getEnvironmentType().name());
        FabricLoader.getInstance().getModContainer("fabricloader").ifPresent(c -> o.addProperty("fabric_loader", c.getMetadata().getVersion().getFriendlyString()));
        FabricLoader.getInstance().getModContainer("blockbuster").ifPresentOrElse(c -> o.addProperty("blockbuster", c.getMetadata().getVersion().getFriendlyString()),
            () -> o.addProperty("blockbuster", "not installed"));

        JsonArray mods = new JsonArray();

        FabricLoader.getInstance().getAllMods().forEach(m ->
        {
            String id = m.getMetadata().getId();

            if (m.getContainingMod().isEmpty() && !id.equals("minecraft") && !id.equals("java"))
            {
                mods.add(id + " " + m.getMetadata().getVersion().getFriendlyString());
            }
        });
        o.add("mods", mods);

        MinecraftServer server = GameThread.server();

        o.addProperty("world_running", server != null);

        if (server != null)
        {
            JsonObject world = GameThread.onServer(() ->
            {
                JsonObject w = new JsonObject();

                w.addProperty("name", server.getWorldData().getLevelName());
                w.addProperty("dedicated", server.isDedicatedServer());
                w.addProperty("average_tick_ms", Math.round(server.getAverageTickTimeNanos() / 10_000L) / 100.0);
                w.addProperty("tick_count", server.getTickCount());

                JsonArray dims = new JsonArray();

                server.levelKeys().forEach(k -> dims.add(k.location().toString()));
                w.add("dimensions", dims);

                JsonArray names = new JsonArray();

                server.getPlayerList().getPlayers().forEach(p -> names.add(p.getGameProfile().getName()));
                w.add("players", names);

                return w;
            });

            o.add("world", world);
        }

        if (McpRuntime.clientStatus != null)
        {
            o.add("client", McpRuntime.clientStatus.get());
        }

        return o;
    }

    /* mc_get_players */

    private static JsonArray players()
    {
        JsonArray array = new JsonArray();

        for (ServerPlayer player : GameThread.requireServer().getPlayerList().getPlayers())
        {
            JsonObject p = new JsonObject();

            p.addProperty("name", player.getGameProfile().getName());
            p.addProperty("uuid", player.getUUID().toString());
            p.addProperty("dimension", player.level().dimension().location().toString());
            p.addProperty("x", round(player.getX()));
            p.addProperty("y", round(player.getY()));
            p.addProperty("z", round(player.getZ()));
            p.addProperty("yaw", round(player.getYRot()));
            p.addProperty("pitch", round(player.getXRot()));
            p.addProperty("gamemode", player.gameMode.getGameModeForPlayer().getName());
            p.addProperty("health", round(player.getHealth()));
            p.addProperty("food", player.getFoodData().getFoodLevel());
            p.addProperty("main_hand", describe(player.getMainHandItem()));
            p.addProperty("off_hand", describe(player.getOffhandItem()));
            array.add(p);
        }

        return array;
    }

    private static double round(double value)
    {
        return Math.round(value * 1000.0) / 1000.0;
    }

    private static String describe(ItemStack stack)
    {
        return stack.isEmpty() ? "empty" : BuiltInRegistries.ITEM.getKey(stack.getItem()) + " x" + stack.getCount();
    }

    /* mc_run_command */

    /** Messages produced by a command are collected here instead of being sent to a console. */
    private static final class Collector implements CommandSource
    {
        final List<String> lines = new ArrayList<>();

        @Override
        public void sendSystemMessage(Component message)
        {
            synchronized (this.lines)
            {
                this.lines.add(message.getString());
            }
        }

        @Override
        public boolean acceptsSuccess()
        {
            return true;
        }

        @Override
        public boolean acceptsFailure()
        {
            return true;
        }

        @Override
        public boolean shouldInformAdmins()
        {
            return false;
        }
    }

    public static ToolResult runCommand(String raw, String playerName) throws Exception
    {
        if (!McpConfig.ALLOW_COMMANDS.get())
        {
            return ToolResult.error("Running commands is disabled in the blockbuster_mcp config (allow_commands = false).");
        }

        String command = raw.strip();

        while (command.startsWith("/"))
        {
            command = command.substring(1);
        }

        if (command.isEmpty())
        {
            return ToolResult.error("Empty command.");
        }

        String first = command.split("\\s+")[0].toLowerCase(Locale.ROOT);

        if (first.contains(":"))
        {
            first = first.substring(first.indexOf(':') + 1);
        }

        for (String blocked : McpConfig.BLOCKED_COMMANDS.get())
        {
            if (blocked.equalsIgnoreCase(first))
            {
                return ToolResult.error("The command '" + first + "' is blocked by the blockbuster_mcp config (blocked_commands).");
            }
        }

        final String finalCommand = command;
        final int level = McpConfig.COMMAND_PERMISSION_LEVEL.get();

        return GameThread.onServer(() ->
        {
            MinecraftServer server = GameThread.requireServer();
            Collector collector = new Collector();
            CommandSourceStack base;

            if (playerName != null && !playerName.isEmpty())
            {
                ServerPlayer player = server.getPlayerList().getPlayerByName(playerName);

                if (player == null)
                {
                    return ToolResult.error("Player '" + playerName + "' is not online.");
                }

                base = player.createCommandSourceStack();
            }
            else
            {
                base = server.createCommandSourceStack();
            }

            CommandSourceStack stack = base.withSource(collector).withPermission(level);

            try
            {
                int result = server.getCommands().getDispatcher().execute(finalCommand, stack);
                StringBuilder out = new StringBuilder("result: ").append(result);

                synchronized (collector.lines)
                {
                    for (String line : collector.lines)
                    {
                        out.append('\n').append(line);
                    }
                }

                return ToolResult.text(out.toString());
            }
            catch (CommandSyntaxException e)
            {
                StringBuilder out = new StringBuilder("command failed: ").append(e.getRawMessage().getString());

                if (e.getInput() != null && e.getCursor() >= 0)
                {
                    int cursor = Math.min(e.getCursor(), e.getInput().length());

                    out.append("\n").append(e.getInput(), 0, cursor).append("<--[HERE]");
                }

                synchronized (collector.lines)
                {
                    for (String line : collector.lines)
                    {
                        out.append('\n').append(line);
                    }
                }

                return ToolResult.error(out.toString());
            }
        });
    }
}
