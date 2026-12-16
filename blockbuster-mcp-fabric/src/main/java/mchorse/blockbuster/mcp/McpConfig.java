package mchorse.blockbuster.mcp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Settings from config/blockbuster_mcp.json. The file is written with defaults on the first start. */
public final class McpConfig
{
    public static final class Value<T>
    {
        private T value;

        private Value(T value)
        {
            this.value = value;
        }

        public T get()
        {
            return this.value;
        }
    }

    public static final Value<Boolean> ENABLED = new Value<>(true);
    public static final Value<String> BIND_ADDRESS = new Value<>("127.0.0.1");
    public static final Value<Integer> PORT = new Value<>(25585);
    public static final Value<String> AUTH_TOKEN = new Value<>("");
    public static final Value<Boolean> ALLOW_COMMANDS = new Value<>(true);
    public static final Value<Integer> COMMAND_PERMISSION_LEVEL = new Value<>(2);
    public static final Value<List<String>> BLOCKED_COMMANDS = new Value<>(
        List.of("stop", "op", "deop", "ban", "ban-ip", "pardon", "pardon-ip", "whitelist", "publish", "debug", "perf", "save-off"));
    public static final Value<Boolean> ALLOW_FILE_WRITES = new Value<>(true);

    private McpConfig()
    {}

    public static void load()
    {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("blockbuster_mcp.json");
        Gson gson = new GsonBuilder().setPrettyPrinting().create();

        if (Files.exists(file))
        {
            try
            {
                JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));

                if (root.isJsonObject())
                {
                    read(root.getAsJsonObject());
                }
            }
            catch (Exception e)
            {
                BlockbusterMcp.LOGGER.warn("Could not read {}, using defaults", file, e);
            }
        }

        try
        {
            Files.createDirectories(file.getParent());
            Files.writeString(file, gson.toJson(write()) + "\n", StandardCharsets.UTF_8);
        }
        catch (IOException e)
        {
            BlockbusterMcp.LOGGER.warn("Could not write {}", file, e);
        }
    }

    private static void read(JsonObject o)
    {
        if (o.has("enabled")) ENABLED.value = o.get("enabled").getAsBoolean();
        if (o.has("bind_address")) BIND_ADDRESS.value = o.get("bind_address").getAsString();
        if (o.has("port")) PORT.value = Math.max(1024, Math.min(65535, o.get("port").getAsInt()));
        if (o.has("auth_token")) AUTH_TOKEN.value = o.get("auth_token").getAsString();
        if (o.has("allow_commands")) ALLOW_COMMANDS.value = o.get("allow_commands").getAsBoolean();
        if (o.has("command_permission_level")) COMMAND_PERMISSION_LEVEL.value = Math.max(0, Math.min(4, o.get("command_permission_level").getAsInt()));
        if (o.has("allow_file_writes")) ALLOW_FILE_WRITES.value = o.get("allow_file_writes").getAsBoolean();

        if (o.has("blocked_commands") && o.get("blocked_commands").isJsonArray())
        {
            List<String> list = new ArrayList<>();

            for (JsonElement e : o.getAsJsonArray("blocked_commands"))
            {
                list.add(e.getAsString());
            }

            BLOCKED_COMMANDS.value = list;
        }
    }

    private static JsonObject write()
    {
        JsonObject o = new JsonObject();

        o.addProperty("enabled", ENABLED.value);
        o.addProperty("bind_address", BIND_ADDRESS.value);
        o.addProperty("port", PORT.value);
        o.addProperty("auth_token", AUTH_TOKEN.value);
        o.addProperty("allow_commands", ALLOW_COMMANDS.value);
        o.addProperty("command_permission_level", COMMAND_PERMISSION_LEVEL.value);

        JsonArray blocked = new JsonArray();

        BLOCKED_COMMANDS.value.forEach(blocked::add);
        o.add("blocked_commands", blocked);
        o.addProperty("allow_file_writes", ALLOW_FILE_WRITES.value);

        return o;
    }
}
