package com.example.gestionale_auto.config;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class StagingEnvironmentGuardTest {
    private Map<String,String> valid() {
        Map<String,String> e = new HashMap<>();
        e.put("DATABASE_URL", "jdbc:mysql://staging-db.example.net:4000/gestionale_auto");
        e.put("DB_USERNAME", "vecto_stage");
        e.put("DB_PASSWORD", "isolated-db-password");
        e.put("JWT_SECRET", "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
        e.put("CORS_ALLOWED_ORIGINS", "https://b3no97.github.io");
        e.put("SUPABASE_URL", "https://stage-project.supabase.co");
        e.put("SUPABASE_KEY", "staging-only-key");
        e.put("SUPABASE_BUCKET", "vecto-staging-images");
        e.put("SUPABASE_ADMIN_BUCKET", "vecto-staging-documents");
        e.put("STAGING_DATABASE_MARKER", "VECTO_STAGING_ONLY");
        e.put("STAGING_STORAGE_MARKER", "VECTO_STAGING_ONLY");
        return e;
    }
    @Test void acceptsDedicatedStagingResources() { assertDoesNotThrow(() -> StagingEnvironmentGuard.validateStaging(valid())); }
    @Test void rejectsMissingSecretsAndMarkers() {
        Map<String,String> e=valid(); e.remove("DB_PASSWORD");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(e));
    }
    @Test void rejectsProductionDatabaseAndBuckets() {
        Map<String,String> productionDb=valid();
        productionDb.put("DATABASE_URL","jdbc:mysql://gestionale-db.example.net:4000/gestionale_auto");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(productionDb));
        Map<String,String> productionBucket=valid();
        productionBucket.put("SUPABASE_BUCKET","auto-images");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(productionBucket));
    }
    @Test void rejectsWeakJwtAndWildcardCors() {
        Map<String,String> weakJwt=valid(); weakJwt.put("JWT_SECRET","weak");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(weakJwt));
        Map<String,String> wildcardCors=valid(); wildcardCors.put("CORS_ALLOWED_ORIGINS","*");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(wildcardCors));
    }
    @Test void productionRejectsStagingSeed() {
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateProduction(Map.of("STAGING_SEED_ADMIN_ENABLED","true")));
        assertDoesNotThrow(() -> StagingEnvironmentGuard.validateProduction(Map.of()));
    }
}
