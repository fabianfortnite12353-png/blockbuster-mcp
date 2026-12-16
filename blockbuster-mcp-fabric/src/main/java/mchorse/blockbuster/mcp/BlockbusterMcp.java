package mchorse.blockbuster.mcp;

import mchorse.blockbuster.mcp.tools.BlockbusterTools;
import mchorse.blockbuster.mcp.tools.CoreTools;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Blockbuster MCP: a Model Context Protocol server inside Minecraft so an AI assistant can drive the game.
 */
public class BlockbusterMcp implements ModInitializer
{
    public static final String MOD_ID = "blockbuster_mcp";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static McpHttpServer server;

    @Override
    public void onInitialize()
    {
        McpConfig.load();

        String version = FabricLoader.getInstance().getModContainer(MOD_ID)
            .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("unknown");

        start(version);
    }

    private static synchronized void start(String version)
    {
        if (!McpConfig.ENABLED.get())
        {
            LOGGER.info("MCP server disabled in config");

            return;
        }

        List<Tool> tools = new ArrayList<>(CoreTools.create());

        tools.addAll(BlockbusterTools.create());

        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT)
        {
            ClientBootstrap.install(tools);
        }

        server = new McpHttpServer(new McpProtocol(tools, version), McpConfig.BIND_ADDRESS.get(), McpConfig.PORT.get(), McpConfig.AUTH_TOKEN.get());

        try
        {
            server.start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> server.close(), "MCP-Shutdown"));
        }
        catch (Exception e)
        {
            LOGGER.error("Could not start the MCP server on {}:{}", McpConfig.BIND_ADDRESS.get(), McpConfig.PORT.get(), e);
            server = null;
        }
    }

    /** Isolated so the client classes are only loaded on the physical client. */
    private static final class ClientBootstrap
    {
        static void install(List<Tool> tools)
        {
            mchorse.blockbuster.mcp.tools.ClientTools.install();
            tools.addAll(mchorse.blockbuster.mcp.tools.ClientTools.create());
        }
    }
}
