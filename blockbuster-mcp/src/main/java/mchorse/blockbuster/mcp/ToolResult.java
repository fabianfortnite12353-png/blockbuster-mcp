package mchorse.blockbuster.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.Base64;

/** Result of a tool call: a list of MCP content blocks (text / image). */
public final class ToolResult
{
    private final JsonArray content = new JsonArray();
    private boolean error;

    public static ToolResult text(String text)
    {
        return new ToolResult().addText(text);
    }

    public static ToolResult error(String text)
    {
        ToolResult result = new ToolResult().addText(text);

        result.error = true;

        return result;
    }

    public ToolResult addText(String text)
    {
        JsonObject block = new JsonObject();

        block.addProperty("type", "text");
        block.addProperty("text", text);
        this.content.add(block);

        return this;
    }

    public ToolResult addImage(byte[] data, String mimeType)
    {
        JsonObject block = new JsonObject();

        block.addProperty("type", "image");
        block.addProperty("data", Base64.getEncoder().encodeToString(data));
        block.addProperty("mimeType", mimeType);
        this.content.add(block);

        return this;
    }

    public JsonObject toJson()
    {
        JsonObject result = new JsonObject();

        result.add("content", this.content);
        result.addProperty("isError", this.error);

        return result;
    }
}
