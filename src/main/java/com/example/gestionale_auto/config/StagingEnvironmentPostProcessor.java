package com.example.gestionale_auto.config;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Profiles;

/** Fail-closed staging validation before Spring creates the datasource. */
public final class StagingEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {
    private static final Set<String> KEYS = Set.of(
        "DATABASE_URL", "DB_USERNAME", "DB_PASSWORD", "JWT_SECRET",
        "CORS_ALLOWED_ORIGINS", "SUPABASE_URL", "SUPABASE_KEY",
        "SUPABASE_BUCKET", "SUPABASE_ADMIN_BUCKET",
        "STAGING_DATABASE_MARKER", "STAGING_STORAGE_MARKER",
        "STAGING_SEED_ADMIN_ENABLED", "R2_STORAGE_ENABLED", "R2_ENDPOINT",
        "R2_ACCESS_KEY_ID", "R2_SECRET_ACCESS_KEY", "R2_IMAGES_BUCKET", "R2_DOCUMENTS_BUCKET", "R2_PUBLIC_BASE_URL"
    );

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Map<String, String> values = new HashMap<>();
        for (String key : KEYS) values.put(key, environment.getProperty(key));
        if (environment.acceptsProfiles(Profiles.of("staging"))) {
            StagingEnvironmentGuard.validateStaging(values);
        } else {
            StagingEnvironmentGuard.validateProduction(values);
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
