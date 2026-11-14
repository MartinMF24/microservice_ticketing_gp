package com.uade.microservices.ticketing.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Filtro de seguridad HTTP para todos los endpoints del microservicio de Ticketing.
 * Aplica cabeceras defensivas OWASP, previene ataques de Path Traversal / Null Byte Injection
 * y verifica autenticación por API Key (X-API-Key) cuando está habilitada.
 */
@Component
public class TicketingSecurityFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(TicketingSecurityFilter.class);
    public static final String API_KEY_HEADER = "X-API-Key";

    private final TicketingSecurityProperties securityProperties;

    public TicketingSecurityFilter(TicketingSecurityProperties securityProperties) {
        this.securityProperties = securityProperties;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        // 1. Cabeceras de Seguridad HTTP obligatorias en toda respuesta
        applySecurityHeaders(response);

        // 2. Detección de Path Traversal / Caracteres de Control en la URI y QueryString
        String requestUri = request.getRequestURI();
        String queryString = request.getQueryString();
        if (containsMaliciousUriCharacters(requestUri) || containsMaliciousUriCharacters(queryString)) {
            log.warn("Petición bloqueada por filtro de seguridad (caracteres maliciosos en URI/Query): method={}, uri={}",
                    request.getMethod(), requestUri);
            writeJsonError(
                    response,
                    HttpStatus.BAD_REQUEST.value(),
                    "Petición rechazada: ruta o parámetros contienen caracteres no permitidos."
            );
            return;
        }

        // 3. Control de Autenticación por API Key cuando está habilitado
        if (securityProperties.isApiKeyEnabled() && !isPublicEndpoint(request)) {
            String providedApiKey = request.getHeader(API_KEY_HEADER);
            String configuredApiKey = securityProperties.getApiKey();

            if (!isValidApiKey(providedApiKey, configuredApiKey)) {
                log.warn("Acceso no autorizado rechazado (X-API-Key inválida o ausente): method={}, uri={}",
                        request.getMethod(), requestUri);
                writeJsonError(
                        response,
                        HttpStatus.UNAUTHORIZED.value(),
                        "No autorizado: API Key inválida o ausente."
                );
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private void applySecurityHeaders(HttpServletResponse response) {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("X-XSS-Protection", "0");
        response.setHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0");
        response.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
    }

    private boolean containsMaliciousUriCharacters(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.contains("..")
                || lower.contains("%2e%2e")
                || lower.contains("%2e.")
                || lower.contains(".%2e")
                || lower.contains("%00")
                || lower.contains("\0")
                || lower.contains("\\")
                || lower.contains("%5c")
                || lower.contains("\r")
                || lower.contains("\n")
                || lower.contains("%0d")
                || lower.contains("%0a")
                || lower.contains("<")
                || lower.contains(">")
                || lower.contains("%3c")
                || lower.contains("%3e")
                || lower.contains(";")
                || lower.contains("%3b");
    }

    private boolean isPublicEndpoint(HttpServletRequest request) {
        String method = request.getMethod();
        String uri = request.getRequestURI();

        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }

        if ("GET".equalsIgnoreCase(method)) {
            return "/".equals(uri)
                    || "/favicon.ico".equals(uri)
                    || "/actuator/health".equals(uri)
                    || "/actuator/info".equals(uri);
        }

        return false;
    }

    private boolean isValidApiKey(String provided, String configured) {
        if (configured == null || configured.isBlank() || provided == null || provided.isBlank()) {
            return false;
        }
        byte[] providedBytes = provided.getBytes(StandardCharsets.UTF_8);
        byte[] configuredBytes = configured.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(providedBytes, configuredBytes);
    }

    private void writeJsonError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String json = String.format("{\"success\":false,\"message\":\"%s\",\"data\":null}", message);
        response.getWriter().write(json);
    }
}
