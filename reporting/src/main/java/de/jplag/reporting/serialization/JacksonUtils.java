package de.jplag.reporting.serialization;

import java.io.File;

import de.jplag.Language;
import de.jplag.frequency.MatchWeightingFunction;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

/**
 * Provides utility functions for Jackson.
 */
public class JacksonUtils {
    private JacksonUtils() {
    }

    /**
     * Creates a new ObjectMapper configured to use JPlag specific serializers.
     * @return The object mapper
     */
    public static ObjectMapper createNewObjectMapper() {
        SimpleModule module = new SimpleModule();
        module.addSerializer(File.class, new FileSerializer());
        module.addSerializer(Language.class, new LanguageSerializer());
        module.addSerializer(Enum.class, new EnumSerializer());
        module.addSerializer(MatchWeightingFunction.class, new SimpleClassNameSerializer());
        return JsonMapper.builderWithJackson2Defaults().addModule(module).build();
    }
}
