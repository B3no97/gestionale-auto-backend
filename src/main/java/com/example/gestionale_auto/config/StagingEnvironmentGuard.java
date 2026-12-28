package com.example.gestionale_auto.config;

import java.net.URI;
import java.util.*;
import java.util.regex.Pattern;

/** Fail-closed isolation checks executed before Spring creates the datasource. */
public final class StagingEnvironmentGuard {
    private static final String MARKER = "VECTO_STAGING_ONLY";
    private static final Set<String> REQUIRED = Set.of(
        "DATABASE_URL", "DB_USERNAME", "DB_PASSWORD", "JWT_SECRET",
        "CORS_ALLOWED_ORIGINS", "SUPABASE_URL", "SUPABASE_KEY",
        "SUPABASE_BUCKET", "SUPABASE_ADMIN_BUCKET",
        "STAGING_DATABASE_MARKER", "STAGING_STORAGE_MARKER"
    );
    private static final List<String> PRODUCTION_MARKERS = List.of(
        "gestionale-auto-prod", "gestionale-db", "gestionale-auto-backend.onrender.com",
        "auto-images", "admin-documents"
    );

    private StagingEnvironmentGuard() {}

    public static void validateStaging(Map<String, String> env) {
        List<String> errors = new ArrayList<>();
        for (String key : REQUIRED) {
            if (blank(env.get(key))) errors.add(key + " is required");
        }
        if (!errors.isEmpty()) throw new IllegalStateException("Unsafe staging configuration: " + String.join(", ", errors));

        if (!MARKER.equals(env.get("STAGING_DATABASE_MARKER")))
            errors.add("STAGING_DATABASE_MARKER must identify a dedicated staging database");
        if (!MARKER.equals(env.get("STAGING_STORAGE_MARKER")))
            errors.add("STAGING_STORAGE_MARKER must identify dedicated staging storage");

        String db = env.get("DATABASE_URL").toLowerCase(Locale.ROOT);
        if (!db.startsWith("jdbc:mysql://")) errors.add("DATABASE_URL must be a MySQL JDBC URL");
        if (PRODUCTION_MARKERS.stream().anyMatch(db::contains))
            errors.add("DATABASE_URL points to a known production resource");

        String jwt = env.get("JWT_SECRET");
        try {
            byte[] key = Base64.getDecoder().decode(jwt);
            if (key.length < 32) errors.add("JWT_SECRET must be base64 with at least 32 random bytes");
        } catch (IllegalArgumentException ex) {
            errors.add("JWT_SECRET must be valid base64");
        }
        if (Pattern.compile("(?i)(password|secret|changeme|example|test123|vecto)").matcher(jwt).find())
            errors.add("JWT_SECRET appears weak or predictable");

        String cors = env.get("CORS_ALLOWED_ORIGINS");
        if (cors.contains("*")) errors.add("CORS_ALLOWED_ORIGINS must not contain wildcard");
        List<String> origins = Arrays.stream(cors.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        if (origins.isEmpty() || origins.stream().anyMatch(o -> !o.startsWith("https://")))
            errors.add("CORS_ALLOWED_ORIGINS must contain explicit HTTPS origins only");
        if (origins.stream().noneMatch(o -> o.equals("https://b3no97.github.io")))
            errors.add("CORS_ALLOWED_ORIGINS must include the GitHub Pages origin");

        String storageUrl = env.get("SUPABASE_URL").toLowerCase(Locale.ROOT);
        if (PRODUCTION_MARKERS.stream().anyMatch(storageUrl::contains))
            errors.add("SUPABASE_URL points to a known production resource");
        for (String key : List.of("SUPABASE_BUCKET", "SUPABASE_ADMIN_BUCKET")) {
            String bucket = env.get(key).toLowerCase(Locale.ROOT);
            if (blank(bucket) || PRODUCTION_MARKERS.contains(bucket) || bucket.equals("auto-images") || bucket.equals("admin-documents"))
                errors.add(key + " must be a dedicated staging bucket");
        }
        if ("true".equalsIgnoreCase(env.get("R2_STORAGE_ENABLED"))) {
            for (String key : List.of("R2_ENDPOINT", "R2_ACCESS_KEY_ID", "R2_SECRET_ACCESS_KEY", "R2_IMAGES_BUCKET", "R2_DOCUMENTS_BUCKET"))
                if (blank(env.get(key))) errors.add(key + " is required when R2_STORAGE_ENABLED=true");
            if (PRODUCTION_MARKERS.stream().anyMatch(s -> Optional.ofNullable(env.get("R2_ENDPOINT")).orElse("").toLowerCase(Locale.ROOT).contains(s)))
                errors.add("R2_ENDPOINT points to a known production resource");
            if ("auto-images".equals(env.get("R2_IMAGES_BUCKET")) || "admin-documents".equals(env.get("R2_DOCUMENTS_BUCKET")))
                errors.add("R2 buckets must be dedicated staging buckets");
        }
        if (!errors.isEmpty()) throw new IllegalStateException("Unsafe staging configuration: " + String.join("; ", errors));
    }

    public static void validateProduction(Map<String, String> env) {
        if ("true".equalsIgnoreCase(env.get("STAGING_SEED_ADMIN_ENABLED")))
            throw new IllegalStateException("Staging seed is forbidden outside the staging profile");
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
}
