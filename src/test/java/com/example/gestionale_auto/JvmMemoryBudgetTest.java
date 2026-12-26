package com.example.gestionale_auto;

import org.junit.jupiter.api.Test;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static org.junit.jupiter.api.Assertions.*;

class JvmMemoryBudgetTest {
    @Test
    void dockerfileRestaEntroIlBudget512MiBConMargineNativo() throws Exception {
        String dockerfile = Files.readString(Path.of("Dockerfile"));
        int heap = flagMiB(dockerfile, "-Xmx");
        int metaspace = flagMiB(dockerfile, "-XX:MaxMetaspaceSize=");
        int codeCache = flagMiB(dockerfile, "-XX:ReservedCodeCacheSize=");
        int direct = flagMiB(dockerfile, "-XX:MaxDirectMemorySize=");
        int budget = heap + metaspace + codeCache + direct;
        assertEquals(192, heap);
        assertEquals(160, metaspace);
        assertEquals(20, codeCache);
        assertEquals(16, direct);
        assertEquals(388, budget);
        assertTrue(512 - budget >= 120, "Deve restare un margine nativo minimo di 120 MiB");
        assertTrue(dockerfile.contains("-XX:+ClassUnloading"));
        assertTrue(dockerfile.contains("-Xss512k"));
        assertTrue(dockerfile.contains("-XX:+UseSerialGC"));
        assertTrue(ManagementFactory.getClassLoadingMXBean().getLoadedClassCount() > 0,
            "La JVM espone il contatore classi; il conteggio CI non misura il Metaspace Render.");
    }

    @Test
    void configurazioneRiduceConcorrenzaEDisabilitaLazyInitialization() throws Exception {
        String properties = Files.readString(Path.of("src/main/resources/application.properties"));
        assertTrue(properties.contains("server.tomcat.threads.max=16"));
        assertTrue(properties.contains("server.tomcat.threads.min-spare=2"));
        assertTrue(properties.contains("server.tomcat.max-connections=32"));
        assertTrue(properties.contains("server.tomcat.accept-count=16"));
        assertTrue(properties.contains("spring.datasource.hikari.maximum-pool-size=3"));
        assertTrue(properties.contains("spring.main.lazy-initialization=false"));
    }

    private int flagMiB(String source, String flag) {
        Matcher matcher = Pattern.compile(Pattern.quote(flag) + "(\\d+)m").matcher(source);
        assertTrue(matcher.find(), "Flag JVM mancante: " + flag);
        return Integer.parseInt(matcher.group(1));
    }
}
