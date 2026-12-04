package de.jplag.regressiontest.helper;

import de.jplag.Language;
import de.jplag.LanguageLoader;

import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * Deserialized a language from a json file.
 */
public class LanguageDeserializer extends ValueDeserializer<Language> {
    @Override
    public Language deserialize(JsonParser jsonParser, DeserializationContext deserializationContext) {
        String name = jsonParser.getString();
        return LanguageLoader.getLanguage(name).orElseThrow(() -> new IllegalStateException(String.format("Language %s not found.", name)));
    }
}
