package de.jplag.reporting.serialization;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * Serializes enums only exporting the name of the enum constant.
 */
public class EnumSerializer extends StdSerializer<Enum> {
    protected EnumSerializer() {
        super(Enum.class);
    }

    @Override
    public void serialize(Enum anEnum, JsonGenerator jsonGenerator, SerializationContext serializerProvider) {
        jsonGenerator.writeString(anEnum.name());
    }
}
