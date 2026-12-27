package org.myfx.controls.aione.SimulatorGameService.engine.util;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Map;

public final class Json {
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN, true);

    private static final ObjectMapper PRETTY = MAPPER.copy()
            .enable(SerializationFeature.INDENT_OUTPUT);

    private Json() {}

    public static String stringify(Object o) {
        try { return MAPPER.writeValueAsString(o); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    public static String pretty(Object o) {
        try { return PRETTY.writeValueAsString(o); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseMap(String json) {
        try { return MAPPER.readValue(json, Map.class); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    public static Object parse(String json) {
        try { return MAPPER.readValue(json, Object.class); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    public static void writeFile(Path path, String content) {
        try {
            if (path.getParent() != null) Files.createDirectories(path.getParent());
            Files.writeString(path, content, StandardCharsets.UTF_8);
        } catch (IOException e) { throw new RuntimeException(e); }
    }

    public static void savePretty(Path path, Object o) {
        writeFile(path, pretty(o));
    }

    public static String readFile(Path path) {
        try { return Files.readString(path, StandardCharsets.UTF_8); }
        catch (IOException e) { throw new RuntimeException(e); }
    }

    public static ObjectMapper mapper() { return MAPPER; }
}