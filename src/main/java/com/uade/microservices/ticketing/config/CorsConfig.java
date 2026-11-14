package com.uade.microservices.ticketing.config;

import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Configuración de políticas de Cross-Origin Resource Sharing (CORS).
 * Prohíbe el uso de comodín '*' por defecto y restringe orígenes, métodos y cabeceras.
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private static final String[] DEFAULT_SAFE_ORIGINS = {
            "http://localhost:3000",
            "http://localhost:5173",
            "http://localhost:8080"
    };

    @Value("${ticketing.cors.allowed-origins:http://localhost:3000,http://localhost:5173,http://localhost:8080}")
    private String[] allowedOrigins;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        String[] sanitizedOrigins = sanitizeOrigins(allowedOrigins);
        registry.addMapping("/**")
                .allowedOrigins(sanitizedOrigins)
                .allowedMethods("GET", "POST", "OPTIONS")
                .allowedHeaders(
                        "Content-Type",
                        "Accept",
                        "Authorization",
                        "X-API-Key",
                        "X-User-Role",
                        "Idempotency-Key",
                        "X-Requested-With",
                        "Origin"
                )
                .maxAge(3600);
    }

    String[] sanitizeOrigins(String[] origins) {
        if (origins == null || origins.length == 0) {
            return DEFAULT_SAFE_ORIGINS;
        }
        String[] filtered = Arrays.stream(origins)
                .filter(origin -> origin != null && !origin.isBlank() && !"*".equals(origin.trim()))
                .map(String::trim)
                .toArray(String[]::new);
        return filtered.length > 0 ? filtered : DEFAULT_SAFE_ORIGINS;
    }
}

