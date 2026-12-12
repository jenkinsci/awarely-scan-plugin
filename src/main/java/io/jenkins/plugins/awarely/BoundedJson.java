package io.jenkins.plugins.awarely;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;

final class BoundedJson {
    static final int CHECK_LIMIT = 32 * 1024 * 1024;
    static final int INVENTORY_LIMIT = 40 * 1024 * 1024;
    static final int MAX_INVENTORY_COMPONENTS = 50_000;
    static final int LIMIT = 5 * 1024 * 1024;
    private static final ObjectMapper MAPPER = new ObjectMapper(JsonFactory.builder()
                    .streamReadConstraints(StreamReadConstraints.builder()
                            .maxNestingDepth(32)
                            .maxStringLength(65536)
                            .maxNumberLength(64)
                            .build())
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private BoundedJson() {}

    static JsonNode readReport(byte[] bytes) throws IOException {
        if (bytes.length > CHECK_LIMIT) throw new IOException("Check size is invalid");
        return readInventory(bytes);
    }

    static JsonNode readInventory(byte[] bytes) throws IOException {
        if (bytes.length > INVENTORY_LIMIT) throw new IOException("Inventory size is invalid");
        // Bound tree growth before materializing untrusted agent input on the controller.
        try (var parser = MAPPER.getFactory().createParser(bytes)) {
            int tokens = 0;
            while (parser.nextToken() != null) {
                if (++tokens > 4_000_000) throw new IOException("Inventory complexity limit exceeded");
            }
        } catch (IOException e) {
            throw new IOException("Inventory is not valid bounded JSON");
        }
        return read(bytes, INVENTORY_LIMIT);
    }

    static JsonNode read(byte[] bytes) throws IOException {
        return read(bytes, LIMIT);
    }

    private static JsonNode read(byte[] bytes, int limit) throws IOException {
        if (bytes.length == 0 || bytes.length > limit) throw new IOException("Result size is invalid");
        try {
            JsonNode n = MAPPER.readTree(bytes);
            if (n == null || !n.isObject()) throw new IOException("Expected a result object");
            return n;
        } catch (IOException e) {
            throw new IOException("Result is not valid bounded JSON");
        }
    }

    static String text(JsonNode n, String key, int limit) throws IOException {
        JsonNode value = n.get(key);
        if (value == null
                || !value.isTextual()
                || value.textValue().length() > limit
                || value.textValue()
                        .codePoints()
                        .anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT)) {
            throw new IOException("Result contains an invalid text field");
        }
        return value.textValue();
    }

    static int count(JsonNode n, String key, int max) throws IOException {
        JsonNode v = n.get(key);
        if (v == null || !v.isIntegralNumber() || !v.canConvertToInt() || v.intValue() < 0 || v.intValue() > max)
            throw new IOException("Result contains an invalid count");
        return v.intValue();
    }
}
