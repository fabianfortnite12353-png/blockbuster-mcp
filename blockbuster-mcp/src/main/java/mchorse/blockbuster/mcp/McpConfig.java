package mchorse.blockbuster.mcp;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

public final class McpConfig
{
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.ConfigValue<String> BIND_ADDRESS;
    public static final ModConfigSpec.IntValue PORT;
    public static final ModConfigSpec.ConfigValue<String> AUTH_TOKEN;
    public static final ModConfigSpec.BooleanValue ALLOW_COMMANDS;
    public static final ModConfigSpec.IntValue COMMAND_PERMISSION_LEVEL;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> BLOCKED_COMMANDS;
    public static final ModConfigSpec.BooleanValue ALLOW_FILE_WRITES;

    static
    {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment("Model Context Protocol server. Connect with e.g.:",
            "  claude mcp add --transport http minecraft http://127.0.0.1:25585/mcp").push("server");

        ENABLED = b.comment("Start the MCP server.").define("enabled", true);
        BIND_ADDRESS = b.comment("Address to bind to. Keep 127.0.0.1 unless you know what you are doing (there is no TLS).")
            .define("bind_address", "127.0.0.1");
        PORT = b.comment("TCP port.").defineInRange("port", 25585, 1024, 65535);
        AUTH_TOKEN = b.comment("If not empty, clients must send 'Authorization: Bearer <token>'. Strongly recommended when bind_address is not loopback.")
            .define("auth_token", "");

        b.pop().push("permissions");

        ALLOW_COMMANDS = b.comment("Allow the mc_run_command tool (and the tools that wrap commands).").define("allow_commands", true);
        COMMAND_PERMISSION_LEVEL = b.comment("Permission level (0-4) commands run with.").defineInRange("command_permission_level", 2, 0, 4);
        BLOCKED_COMMANDS = b.comment("First words of commands that are always refused.")
            .defineListAllowEmpty("blocked_commands", List.of("stop", "op", "deop", "ban", "ban-ip", "pardon", "pardon-ip", "whitelist", "publish", "debug", "perf", "save-off"),
                () -> "stop", o -> o instanceof String);
        ALLOW_FILE_WRITES = b.comment("Allow tools that write files (e.g. bb_model_write).").define("allow_file_writes", true);

        b.pop();

        SPEC = b.build();
    }

    private McpConfig()
    {}
}
