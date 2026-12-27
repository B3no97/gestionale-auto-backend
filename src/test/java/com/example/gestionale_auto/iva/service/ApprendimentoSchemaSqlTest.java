package com.example.gestionale_auto.iva.service;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import static org.junit.jupiter.api.Assertions.*;

class ApprendimentoSchemaSqlTest {
    @Test void initializerCreatesOnlyTheAuthorizedAdditiveTable() throws Exception {
        String sql = new String(new ClassPathResource("db/iva-esempi-apprendimento.sql")
            .getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        var statements = Pattern.compile("(?im)^\\s*(CREATE|ALTER|DROP|TRUNCATE|INSERT|UPDATE|DELETE)\\b")
            .matcher(sql);
        int ddlStatements = 0;
        while (statements.find()) {
            ddlStatements++;
            assertEquals("CREATE", statements.group(1).toUpperCase());
        }
        assertEquals(1, ddlStatements);
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS gestionale_auto.iva_esempi_apprendimento"));
        assertFalse(sql.toUpperCase().contains("ALTER TABLE"));
        assertFalse(sql.toUpperCase().contains("DROP TABLE"));
        assertFalse(sql.toUpperCase().contains("INSERT INTO"));
    }
}
