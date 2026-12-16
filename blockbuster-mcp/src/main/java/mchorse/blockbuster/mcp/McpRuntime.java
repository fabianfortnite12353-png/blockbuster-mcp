package mchorse.blockbuster.mcp;

import com.google.gson.JsonObject;

import java.util.function.Supplier;

/** Static hooks that let client-only code add information without common code referencing client classes. */
public final class McpRuntime
{
    /** Set on the physical client; adds a "client" object to mc_status. */
    public static volatile Supplier<JsonObject> clientStatus;

    private McpRuntime()
    {}

    public static String optString(JsonObject args, String key)
    {
        return args.has(key) && !args.get(key).isJsonNull() ? args.get(key).getAsString() : null;
    }

    public static String requireString(JsonObject args, String key)
    {
        String value = optString(args, key);

        if (value == null || value.isEmpty())
        {
            throw new IllegalArgumentException("Missing required argument '" + key + "'");
        }

        return value;
    }

    public static int optInt(JsonObject args, String key, int fallback)
    {
        return args.has(key) && !args.get(key).isJsonNull() ? args.get(key).getAsInt() : fallback;
    }

    public static boolean optBool(JsonObject args, String key, boolean fallback)
    {
        return args.has(key) && !args.get(key).isJsonNull() ? args.get(key).getAsBoolean() : fallback;
    }
}
