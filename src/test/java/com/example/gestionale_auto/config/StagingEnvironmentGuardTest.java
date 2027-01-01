package com.example.gestionale_auto.config;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class StagingEnvironmentGuardTest {
    private static final String H2_URL = "jdbc:h2:file:/home/hatch/workspace/vecto-staging/data/gestionale_auto;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_ON_EXIT=FALSE;AUTO_SERVER=FALSE;LOCK_TIMEOUT=10000";
    private static final String LOCAL_STORAGE = "file:///home/hatch/workspace/vecto-staging/data/storage";

    private Map<String,String> valid() {
        Map<String,String> e = new HashMap<>();
        e.put("DATABASE_URL", H2_URL);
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
    @Test void acceptsPersistentH2MySqlModeInApprovedDirectory() {
        assertDoesNotThrow(() -> StagingEnvironmentGuard.validateStaging(valid()));
    }
    @Test void acceptsOnlyTheExactIsolatedLocalStorageUrl() {
        Map<String,String> local = valid(); local.put("SUPABASE_URL", LOCAL_STORAGE);
        assertDoesNotThrow(() -> StagingEnvironmentGuard.validateStaging(local));
    }
    @Test void rejectsOtherFileStorageLocationsAndUrlVariants() {
        for (String unsafe : new String[] {
                "file:///tmp/vecto-storage",
                "file:///home/hatch/workspace/vecto-staging/data/storage/../other",
                "file:/home/hatch/workspace/vecto-staging/data/storage",
                "file:///home/hatch/workspace/vecto-staging/data/storage/",
                "file:///home/hatch/workspace/vecto-staging/data/storage?x=1"
        }) {
            Map<String,String> env = valid(); env.put("SUPABASE_URL", unsafe);
            assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(env), unsafe);
        }
    }
    @Test void rejectsMissingSecretsAndMarkers() {
        Map<String,String> e=valid(); e.remove("DB_PASSWORD");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(e));
    }
    @Test void rejectsProductionDatabaseAndBuckets() {
        Map<String,String> productionDb=valid();
        productionDb.put("DATABASE_URL","jdbc:h2:file:/home/hatch/workspace/vecto-staging/data/gestionale_auto-prod;MODE=MySQL");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(productionDb));
        Map<String,String> productionBucket=valid();
        productionBucket.put("SUPABASE_BUCKET","auto-images");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(productionBucket));
    }
    @Test void rejectsInMemoryAndNonH2Databases() {
        Map<String,String> memory=valid(); memory.put("DATABASE_URL","jdbc:h2:mem:gestionale_auto;MODE=MySQL");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(memory));
        Map<String,String> mysql=valid(); mysql.put("DATABASE_URL","jdbc:mysql://gestionale-db.example.net/gestionale_auto");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(mysql));
    }
    @Test void rejectsPathsOutsideStagingDataDirectoryAndPathTraversal() {
        Map<String,String> outside=valid(); outside.put("DATABASE_URL","jdbc:h2:file:/tmp/gestionale_auto;MODE=MySQL");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(outside));
        Map<String,String> traversal=valid(); traversal.put("DATABASE_URL","jdbc:h2:file:/home/hatch/workspace/vecto-staging/data/../other/gestionale_auto;MODE=MySQL");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(traversal));
    }
    @Test void rejectsMissingMySqlModeAndUnsafeH2Options() {
        Map<String,String> noMode=valid(); noMode.put("DATABASE_URL","jdbc:h2:file:/home/hatch/workspace/vecto-staging/data/gestionale_auto");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(noMode));
        Map<String,String> init=valid(); init.put("DATABASE_URL",H2_URL+";INIT=DROP ALL OBJECTS");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(init));
        Map<String,String> autoServer=valid(); autoServer.put("DATABASE_URL",H2_URL.replace("AUTO_SERVER=FALSE","AUTO_SERVER=TRUE"));
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(autoServer));
    }
    @Test void validatesThePublicMinioBaseUrlWhenR2IsEnabled() {
        Map<String,String> localR2 = valid();
        localR2.put("R2_STORAGE_ENABLED", "true");
        localR2.put("R2_ENDPOINT", "http://127.0.0.1:9000");
        localR2.put("R2_ACCESS_KEY_ID", "staging-access");
        localR2.put("R2_SECRET_ACCESS_KEY", "staging-secret");
        localR2.put("R2_IMAGES_BUCKET", "vecto-staging-images");
        localR2.put("R2_DOCUMENTS_BUCKET", "vecto-staging-documents");
        localR2.put("R2_PUBLIC_BASE_URL", "https://staging-storage.example/vecto-staging-images");
        assertDoesNotThrow(() -> StagingEnvironmentGuard.validateStaging(localR2));

        localR2.put("R2_PUBLIC_BASE_URL", "https://gestionale-auto-backend.onrender.com/vecto-staging-images");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(localR2));
        localR2.put("R2_PUBLIC_BASE_URL", "file:///tmp/storage");
        assertThrows(IllegalStateException.class, () -> StagingEnvironmentGuard.validateStaging(localR2));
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
