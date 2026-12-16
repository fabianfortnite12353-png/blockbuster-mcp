package mchorse.blockbuster.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import mchorse.blockbuster.mcp.GameThread;
import mchorse.blockbuster.mcp.McpConfig;
import mchorse.blockbuster.mcp.McpRuntime;
import mchorse.blockbuster.mcp.Schema;
import mchorse.blockbuster.mcp.Tool;
import mchorse.blockbuster.mcp.ToolResult;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.storage.LevelResource;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Tools for Blockbuster data. They work through commands and the on-disk layout
 * (config/blockbuster/..., world/blockbuster/...), so they do not depend on Blockbuster's classes.
 */
public final class BlockbusterTools
{
    private static final Pattern SAFE_NAME = Pattern.compile("[A-Za-z0-9_\\-./ ]+");

    private BlockbusterTools()
    {}

    public static List<Tool> create()
    {
        List<Tool> tools = new ArrayList<>();

        tools.add(new Tool("bb_list",
            "List Blockbuster data by kind: 'scenes' and 'records' (current world, .dat), 'world_models' (current world), "
                + "'models' (config/blockbuster/models, shared custom models), 'skins', 'audio'.",
            Schema.object().enumeration("kind", "What to list.", true, "scenes", "records", "world_models", "models", "skins", "audio").build(),
            args -> ToolResult.text(list(McpRuntime.requireString(args, "kind")))));

        tools.add(new Tool("bb_scene",
            "Control a Blockbuster director scene (wraps '/scene <play|toggle|stop|loop> <name> [flag]').",
            Schema.object()
                .enumeration("action", "play, toggle, stop, or loop.", true, "play", "toggle", "stop", "loop")
                .string("name", "Scene name (see bb_list scenes).", true)
                .bool("flag", "Only for action=loop: the loop value.", false)
                .build(),
            args ->
            {
                String command = "scene " + McpRuntime.requireString(args, "action") + " " + McpRuntime.requireString(args, "name");

                if (args.has("flag"))
                {
                    command += " " + args.get("flag").getAsBoolean();
                }

                return CoreTools.runCommand(command, McpRuntime.optString(args, "player"));
            }));

        tools.add(new Tool("bb_action",
            "Run a Blockbuster '/action ...' command (record, play, stop, ... for actors/players). Pass everything after 'action ', "
                + "e.g. 'record Steve walk' or 'play Steve walk'.",
            Schema.object()
                .string("args", "Arguments after '/action '.", true)
                .string("player", "Run as this player (optional).", false)
                .build(),
            args -> CoreTools.runCommand("action " + McpRuntime.requireString(args, "args"), McpRuntime.optString(args, "player"))));

        tools.add(new Tool("bb_record",
            "Run a Blockbuster '/record ...' command (info, cut, fill, flip, ... on recordings). Pass everything after 'record ', "
                + "e.g. 'info walk'.",
            Schema.object()
                .string("args", "Arguments after '/record '.", true)
                .string("player", "Run as this player (optional).", false)
                .build(),
            args -> CoreTools.runCommand("record " + McpRuntime.requireString(args, "args"), McpRuntime.optString(args, "player"))));

        tools.add(new Tool("bb_model_read",
            "Read a custom model's model.json (config/blockbuster/models/<name>/model.json, or the current world's blockbuster/models).",
            Schema.object()
                .string("name", "Model folder name, e.g. 'steve' or 'mymodels/robot'.", true)
                .bool("world", "Read from the current world instead of the shared config folder.", false)
                .build(),
            args -> ToolResult.text(Files.readString(modelFile(McpRuntime.requireString(args, "name"), McpRuntime.optBool(args, "world", false)), StandardCharsets.UTF_8))));

        tools.add(new Tool("bb_model_write",
            "Create or overwrite a custom model's model.json (validated as JSON, previous file kept as model.json.bak). "
                + "Reload models in game afterwards (e.g. the Blockbuster model editor / 'mc_run_client_command' with the model reload command).",
            Schema.object()
                .string("name", "Model folder name, e.g. 'robot'.", true)
                .string("json", "The complete model.json text.", true)
                .bool("world", "Write into the current world instead of the shared config folder.", false)
                .build(),
            args ->
            {
                if (!McpConfig.ALLOW_FILE_WRITES.get())
                {
                    return ToolResult.error("File writes are disabled in the blockbuster_mcp config (allow_file_writes = false).");
                }

                String json = McpRuntime.requireString(args, "json");
                JsonElement parsed = JsonParser.parseString(json);

                if (!parsed.isJsonObject())
                {
                    return ToolResult.error("model.json must be a JSON object.");
                }

                Path file = modelFile(McpRuntime.requireString(args, "name"), McpRuntime.optBool(args, "world", false));

                Files.createDirectories(file.getParent());

                if (Files.exists(file))
                {
                    Files.copy(file, file.resolveSibling("model.json.bak"), StandardCopyOption.REPLACE_EXISTING);
                }

                Files.writeString(file, json, StandardCharsets.UTF_8);

                return ToolResult.text("Wrote " + file);
            }));

        tools.add(new Tool("bb_nbt_read",
            "Dump a Blockbuster scene or recording (.dat, gzip NBT in the current world) as SNBT text to inspect its content.",
            Schema.object()
                .enumeration("kind", "scene or record.", true, "scene", "record")
                .string("name", "Name without .dat.", true)
                .integer("max_chars", "Truncate the output (default 20000).", false)
                .build(),
            args ->
            {
                String kind = McpRuntime.requireString(args, "kind");
                Path file = worldDir().resolve(kind.equals("scene") ? "scenes" : "records").resolve(safe(McpRuntime.requireString(args, "name")) + ".dat");

                if (!Files.isRegularFile(file))
                {
                    return ToolResult.error("Not found: " + file);
                }

                CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
                String text = tag.toString();
                int max = Math.max(100, McpRuntime.optInt(args, "max_chars", 20000));

                return ToolResult.text(text.length() > max ? text.substring(0, max) + "\n... truncated (" + text.length() + " chars total)" : text);
            }));

        return tools;
    }

    /* helpers */

    private static Path worldDir() throws Exception
    {
        return GameThread.requireServer().getWorldPath(LevelResource.ROOT).resolve("blockbuster");
    }

    private static Path configDir()
    {
        return FabricLoader.getInstance().getConfigDir().resolve("blockbuster");
    }

    /** Rejects names that could escape the data folders. */
    static String safe(String name)
    {
        if (!SAFE_NAME.matcher(name).matches() || name.contains("..") || name.startsWith("/") || name.startsWith("."))
        {
            throw new IllegalArgumentException("Invalid name: " + name);
        }

        return name;
    }

    private static Path modelFile(String name, boolean world) throws Exception
    {
        Path base = (world ? worldDir() : configDir()).resolve("models").normalize();
        Path file = base.resolve(safe(name)).resolve("model.json").normalize();

        if (!file.startsWith(base))
        {
            throw new IllegalArgumentException("Invalid name: " + name);
        }

        return file;
    }

    private static String list(String kind) throws Exception
    {
        Path dir;
        boolean strip = false;

        switch (kind)
        {
            case "scenes" -> { dir = worldDir().resolve("scenes"); strip = true; }
            case "records" -> { dir = worldDir().resolve("records"); strip = true; }
            case "world_models" -> dir = worldDir().resolve("models");
            case "models" -> dir = configDir().resolve("models");
            case "skins" -> dir = configDir().resolve("skins");
            case "audio" -> dir = configDir().resolve("audio");
            default -> throw new IllegalArgumentException("Unknown kind: " + kind);
        }

        if (!Files.isDirectory(dir))
        {
            return "(none - " + dir + " does not exist)";
        }

        final boolean stripDat = strip;
        JsonArray names = new JsonArray();
        boolean models = kind.endsWith("models");

        try (Stream<Path> stream = Files.walk(dir, models ? 3 : 8))
        {
            stream.filter(p -> models ? Files.isDirectory(p) && Files.exists(p.resolve("model.json")) : Files.isRegularFile(p))
                .limit(1000)
                .sorted()
                .forEach(p ->
                {
                    String relative = dir.relativize(p).toString().replace('\\', '/');

                    names.add(stripDat && relative.endsWith(".dat") ? relative.substring(0, relative.length() - 4) : relative);
                });
        }
        catch (IOException e)
        {
            throw new IOException("Cannot list " + dir + ": " + e.getMessage(), e);
        }

        return kind + " (" + names.size() + ") in " + dir + ":\n" + names;
    }
}
