package mchorse.blockbuster.mcp;

import mchorse.blockbuster.mcp.tools.BlockbusterTools;
import mchorse.blockbuster.mcp.tools.CoreTools;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Blockbuster MCP: a Model Context Protocol server inside Minecraft so an AI assistant can drive the game.
 */
@Mod(BlockbusterMcp.MOD_ID)
public class BlockbusterMcp
{
    public static final String MOD_ID = "blockbuster_mcp";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static McpHttpServer server;

    public BlockbusterMcp(IEventBus modBus, ModContainer container)
    {
        container.registerConfig(ModConfig.Type.COMMON, McpConfig.SPEC);

        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(() -> start(container.getModInfo().getVersion().toString())));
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

        if (FMLEnvironment.dist == Dist.CLIENT)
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
