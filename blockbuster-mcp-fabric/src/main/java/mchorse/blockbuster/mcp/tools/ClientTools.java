package mchorse.blockbuster.mcp.tools;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import mchorse.blockbuster.mcp.McpRuntime;
import mchorse.blockbuster.mcp.Schema;
import mchorse.blockbuster.mcp.Tool;
import mchorse.blockbuster.mcp.ToolResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Tools that need the physical client. Only ever loaded when running on the client. */
public final class ClientTools
{
    private ClientTools()
    {}

    public static void install()
    {
        McpRuntime.clientStatus = () ->
        {
            Minecraft mc = Minecraft.getInstance();
            JsonObject o = new JsonObject();

            o.addProperty("screen", mc.screen == null ? "none (in game)" : mc.screen.getClass().getName());
            o.addProperty("in_world", mc.level != null);
            o.addProperty("fps", mc.getFps());
            o.addProperty("window", mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight());
            o.addProperty("paused", mc.isPaused());

            if (mc.player != null)
            {
                o.addProperty("player", mc.player.getGameProfile().getName());
            }

            return o;
        };
    }

    public static List<Tool> create()
    {
        List<Tool> tools = new ArrayList<>();

        tools.add(new Tool("mc_screenshot",
            "Take a screenshot of the game window (what the player currently sees) and return it as an image.",
            Schema.object().integer("max_width", "Downscale to at most this width (default 960, min 160).", false).build(),
            args ->
            {
                int maxWidth = Math.max(160, McpRuntime.optInt(args, "max_width", 960));
                Minecraft mc = Minecraft.getInstance();
                CompletableFuture<byte[]> future = new CompletableFuture<>();

                mc.execute(() ->
                {
                    try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget()))
                    {
                        future.complete(image.asByteArray());
                    }
                    catch (Throwable t)
                    {
                        future.completeExceptionally(t);
                    }
                });

                byte[] png = future.get(15, TimeUnit.SECONDS);

                return new ToolResult().addImage(scale(png, maxWidth), "image/png");
            }));

        tools.add(new Tool("mc_open_world",
            "Open a singleplayer world by its folder name, or create it when it does not exist (creative, cheats on, normal world). "
                + "Works from the title screen; returns immediately, poll mc_status until client.in_world is true.",
            Schema.object()
                .string("name", "World name / save folder name.", true)
                .bool("create_if_missing", "Create the world when it does not exist (default true).", false)
                .build(),
            args ->
            {
                String name = McpRuntime.requireString(args, "name").strip();
                boolean create = McpRuntime.optBool(args, "create_if_missing", true);
                Minecraft mc = Minecraft.getInstance();
                CompletableFuture<String> future = new CompletableFuture<>();

                mc.execute(() ->
                {
                    try
                    {
                        if (mc.level != null)
                        {
                            future.complete("A world is already open; use mc_disconnect first.");

                            return;
                        }

                        if (mc.getLevelSource().levelExists(name))
                        {
                            /* In 1.20.4 loading blocks this thread, so answer first. */
                            future.complete("opening existing world '" + name + "'");
                            mc.createWorldOpenFlows().checkForBackupAndLoad(name, () -> {});
                        }
                        else if (create)
                        {
                            LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.NORMAL, true,
                                new GameRules(), WorldDataConfiguration.DEFAULT);

                            future.complete("creating new world '" + name + "'");
                            mc.createWorldOpenFlows().createFreshLevel(name, settings, WorldOptions.defaultWithRandomSeed(),
                                WorldPresets::createNormalWorldDimensions, mc.screen);
                        }
                        else
                        {
                            future.complete("World '" + name + "' does not exist.");
                        }
                    }
                    catch (Throwable t)
                    {
                        future.completeExceptionally(t);
                    }
                });

                return ToolResult.text(future.get(15, TimeUnit.SECONDS));
            }));

        tools.add(new Tool("mc_disconnect",
            "Leave the current world and return to the title screen (saves a singleplayer world).",
            Schema.object().build(),
            args ->
            {
                Minecraft mc = Minecraft.getInstance();
                CompletableFuture<Boolean> future = new CompletableFuture<>();

                mc.execute(() ->
                {
                    if (mc.level == null)
                    {
                        future.complete(false);

                        return;
                    }

                    mc.level.disconnect();
                    mc.disconnect(new TitleScreen());
                    future.complete(true);
                });

                return future.get(15, TimeUnit.SECONDS) ? ToolResult.text("disconnecting") : ToolResult.error("Not in a world.");
            }));

        tools.add(new Tool("mc_key",
            "Press a keyboard key in the game as if the player typed it (goes through the normal key handling: key bindings in game, "
                + "widgets in screens). 'key' is a GLFW key code (e.g. 48 = '0' which opens the McLib dashboard, 66 = 'B', 256 = Escape, "
                + "257 = Enter, 69 = 'E', 82 = 'R') or a single character. action: tap (default), press or release.",
            Schema.object()
                .string("key", "GLFW key code as number, or a single character.", true)
                .enumeration("action", "tap (press+release, default), press or release.", false, "tap", "press", "release")
                .integer("modifiers", "GLFW modifier bits (1 shift, 2 ctrl, 4 alt). Default 0.", false)
                .build(),
            args ->
            {
                String raw = McpRuntime.requireString(args, "key").strip();
                int key;

                try
                {
                    key = Integer.parseInt(raw);
                }
                catch (NumberFormatException e)
                {
                    if (raw.length() != 1)
                    {
                        return ToolResult.error("key must be a GLFW code or a single character.");
                    }

                    key = Character.toUpperCase(raw.charAt(0));
                }

                String action = McpRuntime.optString(args, "action");
                int modifiers = McpRuntime.optInt(args, "modifiers", 0);
                int finalKey = key;
                Minecraft mc = Minecraft.getInstance();
                CompletableFuture<Boolean> future = new CompletableFuture<>();

                mc.execute(() ->
                {
                    try
                    {
                        long window = mc.getWindow().getWindow();
                        int scan = org.lwjgl.glfw.GLFW.glfwGetKeyScancode(finalKey);

                        if (action == null || action.equals("tap") || action.equals("press"))
                        {
                            mc.keyboardHandler.keyPress(window, finalKey, scan, org.lwjgl.glfw.GLFW.GLFW_PRESS, modifiers);
                        }

                        if (action == null || action.equals("tap") || action.equals("release"))
                        {
                            mc.keyboardHandler.keyPress(window, finalKey, scan, org.lwjgl.glfw.GLFW.GLFW_RELEASE, modifiers);
                        }

                        future.complete(true);
                    }
                    catch (Throwable t)
                    {
                        future.completeExceptionally(t);
                    }
                });

                future.get(10, TimeUnit.SECONDS);

                return ToolResult.text("key " + finalKey + " " + (action == null ? "tap" : action));
            }));

        tools.add(new Tool("mc_mouse_hold",
            "Hold a mouse button in the game world (no screen open) for some milliseconds, e.g. to attack, use an item or fire the "
                + "Blockbuster gun. Goes through the key bindings (attack = left, use = right).",
            Schema.object()
                .integer("button", "0 left (default), 1 right, 2 middle.", false)
                .integer("ms", "How long to hold, default 300, max 10000.", false)
                .build(),
            args ->
            {
                int button = McpRuntime.optInt(args, "button", 0);
                int ms = Math.max(50, Math.min(10000, McpRuntime.optInt(args, "ms", 300)));
                Minecraft mc = Minecraft.getInstance();
                com.mojang.blaze3d.platform.InputConstants.Key key = com.mojang.blaze3d.platform.InputConstants.Type.MOUSE.getOrCreate(button);
                CompletableFuture<Boolean> down = new CompletableFuture<>();

                mc.execute(() ->
                {
                    net.minecraft.client.KeyMapping.set(key, true);
                    net.minecraft.client.KeyMapping.click(key);
                    down.complete(true);
                });

                down.get(10, TimeUnit.SECONDS);
                Thread.sleep(ms);

                CompletableFuture<Boolean> up = new CompletableFuture<>();

                mc.execute(() ->
                {
                    net.minecraft.client.KeyMapping.set(key, false);
                    up.complete(true);
                });

                up.get(10, TimeUnit.SECONDS);

                return ToolResult.text("held mouse button " + button + " for " + ms + " ms");
            }));

        tools.add(new Tool("mc_type",
            "Type text into the focused text field of the open screen (character input).",
            Schema.object().string("text", "Text to type.", true).build(),
            args ->
            {
                String text = McpRuntime.requireString(args, "text");
                Minecraft mc = Minecraft.getInstance();
                CompletableFuture<Boolean> future = new CompletableFuture<>();

                mc.execute(() ->
                {
                    try
                    {
                        if (mc.screen == null)
                        {
                            future.complete(false);

                            return;
                        }

                        for (char c : text.toCharArray())
                        {
                            mc.screen.charTyped(c, 0);
                        }

                        future.complete(true);
                    }
                    catch (Throwable t)
                    {
                        future.completeExceptionally(t);
                    }
                });

                return future.get(10, TimeUnit.SECONDS) ? ToolResult.text("typed " + text.length() + " chars") : ToolResult.error("No screen is open.");
            }));

        tools.add(new Tool("mc_click",
            "Click with the mouse on the open screen at window pixel coordinates (as seen in mc_screenshot at full size; "
                + "if you downscaled the screenshot, scale the coordinates back). Needs an open screen.",
            Schema.object()
                .integer("x", "X in window pixels.", true)
                .integer("y", "Y in window pixels.", true)
                .integer("button", "0 left (default), 1 right, 2 middle.", false)
                .build(),
            args ->
            {
                int x = McpRuntime.optInt(args, "x", 0);
                int y = McpRuntime.optInt(args, "y", 0);
                int button = McpRuntime.optInt(args, "button", 0);
                Minecraft mc = Minecraft.getInstance();
                double scale0 = mc.getWindow().getGuiScale();
                double mx = x / scale0;
                double my = y / scale0;
                String[] result = new String[2];

                /* GUI widgets (McLib) decide hover during rendering, so every phase gets a frame in between. */
                for (int phase = 0; phase < 3; phase++)
                {
                    int ph = phase;
                    CompletableFuture<Boolean> step = new CompletableFuture<>();

                    mc.execute(() ->
                    {
                        try
                        {
                            if (mc.screen == null)
                            {
                                result[0] = "No screen is open.";
                                step.complete(false);

                                return;
                            }

                            if (ph == 0) mc.screen.mouseMoved(mx, my);
                            else if (ph == 1) result[1] = String.valueOf(mc.screen.mouseClicked(mx, my, button));
                            else
                            {
                                mc.screen.mouseReleased(mx, my, button);
                                result[0] = "clicked (" + x + "," + y + ") -> gui (" + mx + "," + my + ") scale " + scale0 + " screen " + mc.screen.width + "x" + mc.screen.height + " handled=" + result[1] + " on " + mc.screen.getClass().getSimpleName();
                            }

                            step.complete(true);
                        }
                        catch (Throwable t)
                        {
                            step.completeExceptionally(t);
                        }
                    });

                    if (!step.get(10, TimeUnit.SECONDS))
                    {
                        break;
                    }

                    Thread.sleep(120);
                }

                return ToolResult.text(result[0]);
            }));

        tools.add(new Tool("mc_run_client_command",
            "Run a client-side command (those registered by mods like Blockbuster's /model or /itemnbt, which never reach the server). "
                + "Requires being in a world. The command output appears in the game chat; use mc_screenshot to read it.",
            Schema.object().string("command", "The command, with or without leading slash.", true).build(),
            args ->
            {
                String command = McpRuntime.requireString(args, "command").strip();

                while (command.startsWith("/"))
                {
                    command = command.substring(1);
                }

                Minecraft mc = Minecraft.getInstance();
                String finalCommand = command;
                CompletableFuture<Boolean> future = new CompletableFuture<>();

                mc.execute(() ->
                {
                    if (mc.player == null)
                    {
                        future.complete(false);

                        return;
                    }

                    mc.player.connection.sendCommand(finalCommand);
                    future.complete(true);
                });

                return future.get(10, TimeUnit.SECONDS) ? ToolResult.text("sent: /" + finalCommand) : ToolResult.error("Not in a world.");
            }));

        return tools;
    }

    private static byte[] scale(byte[] png, int maxWidth) throws Exception
    {
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(png));

        if (source == null || source.getWidth() <= maxWidth)
        {
            return png;
        }

        int width = maxWidth;
        int height = Math.max(1, Math.round(source.getHeight() * (width / (float) source.getWidth())));
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = target.createGraphics();

        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(source, 0, 0, width, height, null);
        g.dispose();

        ByteArrayOutputStream out = new ByteArrayOutputStream();

        ImageIO.write(target, "png", out);

        return out.toByteArray();
    }
}
