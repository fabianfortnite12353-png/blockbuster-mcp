package mchorse.blockbuster.mcp;

import com.google.gson.JsonObject;

/** One MCP tool: name, description, JSON schema of the arguments and the handler. */
public record Tool(String name, String description, JsonObject inputSchema, Handler handler)
{
    @FunctionalInterface
    public interface Handler
    {
        ToolResult call(JsonObject arguments) throws Exception;
    }
}
