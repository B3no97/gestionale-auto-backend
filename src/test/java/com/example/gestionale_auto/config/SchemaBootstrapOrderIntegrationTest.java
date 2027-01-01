package com.example.gestionale_auto.config;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;

@SpringBootTest(
    classes = SchemaBootstrapOrderIntegrationTest.ProbeApplication.class,
    properties = {
        "spring.datasource.url=jdbc:h2:mem:gestionale-auto-prod-catalog;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.properties.hibernate.default_schema=gestionale_auto",
        "spring.sql.init.mode=never"
    }
)
class SchemaBootstrapOrderIntegrationTest {
    @Test
    void entityManagerFactoryValidatesAgainstTableCreatedByApprovedRunner() {
        // Context startup itself is the assertion: Hibernate validate succeeds only if
        // ApprovedSchemaMigration has created the probe table before EntityManagerFactory.
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = ProbeEntity.class)
    @Import(ApprovedSchemaMigration.class)
    static class ProbeApplication {
    }

    @Entity
    @Table(name = "iva_operazioni_idempotenti")
    public static class ProbeEntity {
        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        @Column(nullable = false, length = 120)
        private String ambito;

        @Column(nullable = false, length = 128)
        private String chiave;

        @Column(name = "hash_richiesta", nullable = false, columnDefinition = "CHAR(64)")
        private String hashRichiesta;

        @Column(nullable = false, length = 20)
        private String stato;

        @Column(name = "tipo_risposta", length = 255)
        private String tipoRisposta;

        @Lob
        @Column(name = "risposta_json", columnDefinition = "CLOB")
        private String rispostaJson;

        @Column(name = "creata_il", nullable = false)
        private LocalDateTime creataIl;

        @Column(name = "completata_il")
        private LocalDateTime completataIl;

        public ProbeEntity() {
        }
    }
}
