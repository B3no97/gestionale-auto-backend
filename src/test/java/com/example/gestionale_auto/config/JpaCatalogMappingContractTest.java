package com.example.gestionale_auto.config;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import static org.junit.jupiter.api.Assertions.*;

class JpaCatalogMappingContractTest {
    @Test
    void everyJpaEntityResolvesThroughTheJdbcCatalogNotALegacySchemaQualifier() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        var entities = scanner.findCandidateComponents("com.example.gestionale_auto");
        assertFalse(entities.isEmpty(), "Nessuna entità JPA trovata nel package applicativo.");

        for (var definition : entities) {
            Class<?> type = Class.forName(definition.getBeanClassName());
            Table table = type.getAnnotation(Table.class);
            if (table != null) {
                assertTrue(table.schema().isBlank(),
                        () -> type.getName() + " dichiara schema hardcoded: " + table.schema());
            }
        }
    }
}
