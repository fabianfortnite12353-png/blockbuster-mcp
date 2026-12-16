package mchorse.blockbuster.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/** MCP (JSON-RPC 2.0) request handling. Transport independent. */
public final class McpProtocol
{
    private static final Logger LOGGER = LoggerFactory.getLogger("blockbuster_mcp");

    public static final List<String> SUPPORTED_VERSIONS = List.of("2025-06-18", "2025-03-26", "2024-11-05");

    private static final String INSTRUCTIONS = """
        This is the Minecraft game running with the Blockbuster MCP mod. Use mc_status first to see what is running.
        mc_run_command executes any (non-blocked) command on the server, e.g. 'scene play intro', 'action record Steve walk',
        'time set day'. mc_screenshot shows what the game currently renders. The bb_* tools list and edit Blockbuster data
        (scenes, recordings, custom model.json files) without needing the GUI.
        """;

    private final List<Tool> tools;
    private final String version;

    public McpProtocol(List<Tool> tools, String version)
    {
        this.tools = tools;
        this.version = version;
    }

    /** @return the response body, or {@code null} if nothing is to be sent (notifications only). */
    public String handle(String body)
    {
        JsonElement parsed;

        try
        {
            parsed = JsonParser.parseString(body);
        }
        catch (Exception e)
        {
            return error(null, -32700, "Parse error").toString();
        }

        if (parsed.isJsonArray())
        {
            JsonArray out = new JsonArray();

            for (JsonElement element : parsed.getAsJsonArray())
            {
                JsonObject response = element.isJsonObject() ? this.handleOne(element.getAsJsonObject()) : error(null, -32600, "Invalid Request");

                if (response != null)
                {
                    out.add(response);
                }
            }

            return out.size() == 0 ? null : out.toString();
        }

        if (!parsed.isJsonObject())
        {
            return error(null, -32600, "Invalid Request").toString();
        }

        JsonObject response = this.handleOne(parsed.getAsJsonObject());

        return response == null ? null : response.toString();
    }

    private JsonObject handleOne(JsonObject request)
    {
        JsonElement id = request.get("id");
        String method = request.has("method") && request.get("method").isJsonPrimitive() ? request.get("method").getAsString() : null;

        if (method == null)
        {
            /* a response or garbage from the client: ignore */
            return id == null ? null : error(id, -32600, "Invalid Request");
        }

        boolean notification = id == null;
        JsonObject params = request.has("params") && request.get("params").isJsonObject() ? request.getAsJsonObject("params") : new JsonObject();

        try
        {
            JsonElement result = switch (method)
            {
                case "initialize" -> this.initialize(params);
                case "ping" -> new JsonObject();
                case "tools/list" -> this.listTools();
                case "tools/call" -> this.callTool(params);
                case "resources/list" -> emptyList("resources");
                case "resources/templates/list" -> emptyList("resourceTemplates");
                case "prompts/list" -> emptyList("prompts");
                default -> null;
            };

            if (notification)
            {
                return null;
            }

            if (result == null)
            {
                return error(id, -32601, "Method not found: " + method);
            }

            JsonObject response = new JsonObject();

            response.addProperty("jsonrpc", "2.0");
            response.add("id", id);
            response.add("result", result);

            return response;
        }
        catch (IllegalArgumentException e)
        {
            return notification ? null : error(id, -32602, e.getMessage());
        }
        catch (Throwable t)
        {
            LOGGER.error("MCP request '{}' failed", method, t);

            return notification ? null : error(id, -32603, "Internal error: " + t);
        }
    }

    private JsonObject initialize(JsonObject params)
    {
        String requested = params.has("protocolVersion") ? params.get("protocolVersion").getAsString() : null;
        String version = requested != null && SUPPORTED_VERSIONS.contains(requested) ? requested : SUPPORTED_VERSIONS.get(0);

        JsonObject result = new JsonObject();
        JsonObject capabilities = new JsonObject();
        JsonObject toolsCap = new JsonObject();
        JsonObject info = new JsonObject();

        toolsCap.addProperty("listChanged", false);
        capabilities.add("tools", toolsCap);

        info.addProperty("name", "blockbuster-mcp");
        info.addProperty("version", this.version);

        result.addProperty("protocolVersion", version);
        result.add("capabilities", capabilities);
        result.add("serverInfo", info);
        result.addProperty("instructions", INSTRUCTIONS.strip());

        return result;
    }

    private JsonObject listTools()
    {
        JsonArray array = new JsonArray();

        for (Tool tool : this.tools)
        {
            JsonObject object = new JsonObject();

            object.addProperty("name", tool.name());
            object.addProperty("description", tool.description());
            object.add("inputSchema", tool.inputSchema());
            array.add(object);
        }

        JsonObject result = new JsonObject();

        result.add("tools", array);

        return result;
    }

    private JsonObject callTool(JsonObject params)
    {
        if (!params.has("name"))
        {
            throw new IllegalArgumentException("Missing tool name");
        }

        String name = params.get("name").getAsString();
        JsonObject arguments = params.has("arguments") && params.get("arguments").isJsonObject() ? params.getAsJsonObject("arguments") : new JsonObject();

        for (Tool tool : this.tools)
        {
            if (tool.name().equals(name))
            {
                try
                {
                    return tool.handler().call(arguments).toJson();
                }
                catch (Throwable t)
                {
                    LOGGER.warn("Tool {} failed", name, t);

                    String message = t.getMessage() != null ? t.getMessage() : t.toString();

                    return ToolResult.error(t.getClass().getSimpleName() + ": " + message).toJson();
                }
            }
        }

        throw new IllegalArgumentException("Unknown tool: " + name);
    }

    private static JsonObject emptyList(String key)
    {
        JsonObject result = new JsonObject();

        result.add(key, new JsonArray());

        return result;
    }

    private static JsonObject error(JsonElement id, int code, String message)
    {
        JsonObject response = new JsonObject();
        JsonObject error = new JsonObject();

        error.addProperty("code", code);
        error.addProperty("message", message);

        response.addProperty("jsonrpc", "2.0");
        response.add("id", id == null ? com.google.gson.JsonNull.INSTANCE : id);
        response.add("error", error);

        return response;
    }
}
