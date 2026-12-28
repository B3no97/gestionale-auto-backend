package com.example.gestionale_auto;

import com.example.gestionale_auto.config.StagingEnvironmentGuard;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.Arrays;
import java.util.Map;

@SpringBootApplication
@EnableScheduling
public class GestionaleAutoApplication {

    public static void main(String[] args) {
        String active = System.getenv().getOrDefault("SPRING_PROFILES_ACTIVE", "");
        for (String arg : args) {
            if (arg.startsWith("--spring.profiles.active=")) active = arg.substring("--spring.profiles.active=".length());
        }
        Map<String, String> env = System.getenv();
        if (Arrays.stream(active.split(",")).map(String::trim).anyMatch("staging"::equals)) {
            StagingEnvironmentGuard.validateStaging(env);
        } else {
            StagingEnvironmentGuard.validateProduction(env);
        }
        SpringApplication.run(GestionaleAutoApplication.class, args);
    }
}
