package com.example.gestionale_auto.config;

import java.net.URI;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

/** Fail-closed isolation checks executed before Spring creates the datasource. */
public final class StagingEnvironmentGuard {
    private static final String MARKER = "VECTO_STAGING_ONLY";
    private static final Path STAGING_DATA_DIR = Path.of("/home/hatch/workspace/vecto-staging/data").normalize();
    private static final String STAGING_FILE_STORAGE_URL = "file:///home/hatch/workspace/vecto-staging/data/storage";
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

        validateH2FileUrl(env.get("DATABASE_URL"), errors);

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

        validateStorageUrl(env.get("SUPABASE_URL"), errors);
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
            String publicBase = env.get("R2_PUBLIC_BASE_URL");
            if (blank(publicBase)) {
                errors.add("R2_PUBLIC_BASE_URL is required when R2_STORAGE_ENABLED=true");
            } else {
                try {
                    URI uri = URI.create(publicBase);
                    if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                            || !List.of("http", "https").contains(uri.getScheme()))
                        errors.add("R2_PUBLIC_BASE_URL must be an HTTP(S) URL without credentials, query, or fragment");
                    if (PRODUCTION_MARKERS.stream().anyMatch(s -> publicBase.toLowerCase(Locale.ROOT).contains(s)))
                        errors.add("R2_PUBLIC_BASE_URL points to a known production resource");
                } catch (IllegalArgumentException ex) {
                    errors.add("R2_PUBLIC_BASE_URL is not a valid URL");
                }
            }
            if ("auto-images".equals(env.get("R2_IMAGES_BUCKET")) || "admin-documents".equals(env.get("R2_DOCUMENTS_BUCKET")))
                errors.add("R2 buckets must be dedicated staging buckets");
        }
        if (!errors.isEmpty()) throw new IllegalStateException("Unsafe staging configuration: " + String.join("; ", errors));
    }

    private static void validateStorageUrl(String value, List<String> errors) {
        if (value.startsWith("file:")) {
            if (!STAGING_FILE_STORAGE_URL.equals(value))
                errors.add("SUPABASE_URL file storage must use exactly " + STAGING_FILE_STORAGE_URL);
            return;
        }
        String storageUrl = value.toLowerCase(Locale.ROOT);
        if (PRODUCTION_MARKERS.stream().anyMatch(storageUrl::contains))
            errors.add("SUPABASE_URL points to a known production resource");
    }

    private static void validateH2FileUrl(String value, List<String> errors) {
        String url = value.trim();
        String lower = url.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("jdbc:h2:file:")) {
            errors.add("DATABASE_URL must be a persistent H2 file URL in the approved staging directory");
            return;
        }
        if (lower.contains("mem:") || lower.contains("inmemory") || lower.contains("gestionale-auto-prod")
                || lower.contains("gestionale-db") || lower.contains("auto-images") || lower.contains("admin-documents")) {
            errors.add("DATABASE_URL contains a forbidden in-memory or production identifier");
            return;
        }

        String[] parts = url.substring("jdbc:h2:file:".length()).split(";", -1);
        String rawPath = parts[0];
        try {
            Path dbPath = Path.of(rawPath);
            if (!dbPath.isAbsolute() || !dbPath.normalize().equals(dbPath)
                    || !dbPath.startsWith(STAGING_DATA_DIR)
                    || !dbPath.equals(STAGING_DATA_DIR.resolve("gestionale_auto"))) {
                errors.add("DATABASE_URL must use exactly " + STAGING_DATA_DIR.resolve("gestionale_auto"));
            }
        } catch (RuntimeException ex) {
            errors.add("DATABASE_URL contains an invalid filesystem path");
        }

        Map<String, String> options = new HashMap<>();
        for (int i = 1; i < parts.length; i++) {
            String option = parts[i].trim();
            int separator = option.indexOf('=');
            if (separator <= 0) {
                errors.add("DATABASE_URL contains an invalid H2 option");
                continue;
            }
            String key = option.substring(0, separator).toUpperCase(Locale.ROOT);
            String optionValue = option.substring(separator + 1);
            if (options.putIfAbsent(key, optionValue) != null)
                errors.add("DATABASE_URL contains duplicate H2 option " + key);
        }
        if (!"MYSQL".equalsIgnoreCase(options.get("MODE")))
            errors.add("DATABASE_URL must enable H2 MODE=MySQL");
        Set<String> allowed = Set.of("MODE", "DATABASE_TO_LOWER", "DEFAULT_NULL_ORDERING", "DB_CLOSE_ON_EXIT", "AUTO_SERVER", "LOCK_TIMEOUT");
        for (String key : options.keySet()) {
            if (!allowed.contains(key)) errors.add("DATABASE_URL contains unsupported H2 option " + key);
        }
        if (options.containsKey("AUTO_SERVER") && !"FALSE".equalsIgnoreCase(options.get("AUTO_SERVER")))
            errors.add("DATABASE_URL must not enable H2 AUTO_SERVER");
        if (options.containsKey("DB_CLOSE_ON_EXIT") && !"FALSE".equalsIgnoreCase(options.get("DB_CLOSE_ON_EXIT")))
            errors.add("DATABASE_URL must disable DB_CLOSE_ON_EXIT for controlled shutdown");
    }

    public static void validateProduction(Map<String, String> env) {
        if ("true".equalsIgnoreCase(env.get("STAGING_SEED_ADMIN_ENABLED")))
            throw new IllegalStateException("Staging seed is forbidden outside the staging profile");
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
}
