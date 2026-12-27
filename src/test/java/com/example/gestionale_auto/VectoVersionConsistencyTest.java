package com.example.gestionale_auto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class VectoVersionConsistencyTest {
    private static final Pattern VERSION_LITERAL = Pattern.compile("\\\"2026-\\d{2}-\\d{2}\\.\\d+\\\"");

    @Test
    void onlyCanonicalClassDefinesBackendVersion() throws Exception {
        Path root = Path.of("src/main/java");
        List<Path> offenders;
        try (Stream<Path> paths = Files.walk(root)) {
            offenders = paths.filter(p -> p.toString().endsWith(".java"))
                .filter(p -> !p.endsWith("VectoBuildInfo.java"))
                .filter(p -> {
                    try { return VERSION_LITERAL.matcher(Files.readString(p)).find(); }
                    catch (Exception ex) { throw new RuntimeException(ex); }
                }).toList();
        }
        assertTrue(offenders.isEmpty(), "Versioni backend hardcoded fuori da VectoBuildInfo: " + offenders);
        assertEquals("2026-12-27.24", VectoBuildInfo.VERSION);
    }
}
