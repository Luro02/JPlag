package de.jplag.reporting.serialization;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import de.jplag.clustering.ClusteringAlgorithm;

import tools.jackson.databind.ObjectMapper;

class SerializationTest {
    @Test
    void testEnumSerialization() {
        ObjectMapper mapper = JacksonUtils.createNewObjectMapper();

        assertEquals("\"" + ClusteringAlgorithm.SPECTRAL.name() + "\"", mapper.writeValueAsString(ClusteringAlgorithm.SPECTRAL));
    }
}
