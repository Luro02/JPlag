package de.jplag.reporting.serialization;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * Serializes any object with just it's simple classname converted to uppercase.
 */
public class SimpleClassNameSerializer extends StdSerializer<Object> {
    protected SimpleClassNameSerializer() {
        super(Object.class);
    }

    @Override
    public void serialize(Object o, JsonGenerator jsonGenerator, SerializationContext serializerProvider) {
        jsonGenerator.writeString(o.getClass().getSimpleName().toUpperCase());
    }
}
