package de.jplag.reporting.jsonfactory;

import java.nio.file.Path;
import java.util.Map;

import de.jplag.analysis.NormalizationSnapshot.TokenData;
import de.jplag.analysis.SourceRegion;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.ObjectWriter;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.StdSerializer;

/** Serializes token snapshots with the paths and correspondence keys of one archived submission. */
public final class ReportTokenSerializer extends StdSerializer<TokenData> {
    private static final ObjectWriter WRITER = JsonMapper.builderWithJackson2Defaults()
            .addModule(new SimpleModule().addSerializer(new ReportTokenSerializer())).build().writer();

    private ReportTokenSerializer() {
        super(TokenData.class);
    }

    /**
     * @param files original source paths mapped to their archive paths
     * @param keys correspondence keys owned by this submission's export. Write the comparison stream first so its keys
     * match its indices.
     * @param comparisonStream whether to emit explicit comparison indices or the normalization attribution
     * @return the writer for this archive entry
     */
    public static ObjectWriter writer(Map<Path, String> files, Map<String, Integer> keys, boolean comparisonStream) {
        return WRITER.withAttribute(Archive.class, new Archive(files, keys, comparisonStream));
    }

    @Override
    public void serialize(TokenData token, JsonGenerator generator, SerializationContext context) {
        var archive = (Archive) context.getAttribute(Archive.class);
        int key = archive.keys().computeIfAbsent(token.identity(), _ -> archive.keys().size());

        generator.writeStartObject();
        if (archive.comparisonStream()) {
            generator.writeNumberProperty("index", key);
        }
        generator.writeStringProperty("type", token.type());
        generator.writeName("region");
        writeRegion(token.region(), archive.files(), generator);
        generator.writeBooleanProperty("fileEnd", token.fileEnd());
        generator.writeNumberProperty("correspondenceKey", key);
        if (!archive.comparisonStream()) {
            generator.writePOJOProperty("transformations", token.transformations());
        }
        generator.writeEndObject();
    }

    private static void writeRegion(SourceRegion region, Map<Path, String> files, JsonGenerator generator) {
        String file = region == null ? null : files.get(region.file());
        if (file == null) {
            generator.writeNull();
            return;
        }
        generator.writeStartObject();
        generator.writeStringProperty("file", file);
        generator.writeNumberProperty("startLine", region.startLine());
        generator.writeNumberProperty("startColumn", region.startColumn());
        generator.writeNumberProperty("endLine", region.endLine());
        generator.writeNumberProperty("endColumn", region.endColumn());
        generator.writeEndObject();
    }

    private record Archive(Map<Path, String> files, Map<String, Integer> keys, boolean comparisonStream) {
    }
}
