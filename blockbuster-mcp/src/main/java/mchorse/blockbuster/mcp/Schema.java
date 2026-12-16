package mchorse.blockbuster.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** Tiny builder for JSON-schema objects used by tool definitions. */
public final class Schema
{
    private final JsonObject properties = new JsonObject();
    private final JsonArray required = new JsonArray();

    public static Schema object()
    {
        return new Schema();
    }

    public Schema string(String name, String description, boolean isRequired)
    {
        return this.add(name, "string", description, isRequired);
    }

    public Schema integer(String name, String description, boolean isRequired)
    {
        return this.add(name, "integer", description, isRequired);
    }

    public Schema bool(String name, String description, boolean isRequired)
    {
        return this.add(name, "boolean", description, isRequired);
    }

    public Schema enumeration(String name, String description, boolean isRequired, String... values)
    {
        this.add(name, "string", description, isRequired);

        JsonArray array = new JsonArray();

        for (String value : values)
        {
            array.add(value);
        }

        this.properties.getAsJsonObject(name).add("enum", array);

        return this;
    }

    private Schema add(String name, String type, String description, boolean isRequired)
    {
        JsonObject property = new JsonObject();

        property.addProperty("type", type);
        property.addProperty("description", description);
        this.properties.add(name, property);

        if (isRequired)
        {
            this.required.add(name);
        }

        return this;
    }

    public JsonObject build()
    {
        JsonObject schema = new JsonObject();

        schema.addProperty("type", "object");
        schema.add("properties", this.properties);

        if (this.required.size() > 0)
        {
            schema.add("required", this.required);
        }

        return schema;
    }
}
