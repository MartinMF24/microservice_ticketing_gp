package com.uade.microservices.ticketing.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Filtro de seguridad HTTP para todos los endpoints del microservicio de Ticketing.
 * Aplica cabeceras defensivas OWASP, previene ataques de Path Traversal / Null Byte Injection,
 * ejecuta Rate Limiting en memoria (429 Too Many Requests), verifica autenticación por API Key (401)
 * y aplica Autorización de Nivel de Función / BFLA (403 Forbidden) con respuestas RFC 9457.
 */
@Component
public class TicketingSecurityFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(TicketingSecurityFilter.class);
    public static final String API_KEY_HEADER = "X-API-Key";
    public static final String USER_ROLE_HEADER = "X-User-Role";

    private static final Set<String> ALLOWED_ADMIN_ROLES = Set.of("ADMIN", "SYSTEM", "ETL", "SERVICE");
    private static final int MAX_RATE_LIMIT_BUCKETS = 1000;

    private final TicketingSecurityProperties securityProperties;
    private final ConcurrentHashMap<String, WindowCounter> rateLimitBuckets = new ConcurrentHashMap<>();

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
                    request.getMethod(), sanitizeForLog(requestUri));
            writeJsonError(
                    response,
                    HttpStatus.BAD_REQUEST,
                    "Petición rechazada: ruta o parámetros contienen caracteres no permitidos.",
                    requestUri
            );
            return;
        }

        if (!isPublicEndpoint(request)) {
            // 3. Control de Autenticación por API Key (401 Unauthorized) cuando está habilitado
            String providedApiKey = request.getHeader(API_KEY_HEADER);
            if (securityProperties.isApiKeyEnabled()) {
                String configuredApiKey = securityProperties.getApiKey();
                String configuredAdminKey = securityProperties.getAdminApiKey();

                boolean validStandardKey = isValidApiKey(providedApiKey, configuredApiKey);
                boolean validAdminKey = isValidApiKey(providedApiKey, configuredAdminKey);

                if (!validStandardKey && !validAdminKey) {
                    log.warn("Acceso no autorizado rechazado (X-API-Key inválida o ausente): method={}, uri={}",
                            request.getMethod(), sanitizeForLog(requestUri));
                    writeJsonError(
                            response,
                            HttpStatus.UNAUTHORIZED,
                            "No autorizado: API Key inválida o ausente.",
                            requestUri
                    );
                    return;
                }
            }

            // 4. Control de Autorización a Nivel de Función - BFLA (403 Forbidden)
            if (isAdminSyncMutationEndpoint(request) && !isAuthorizedForAdminSync(request, providedApiKey)) {
                log.warn("Acceso prohibido por BFLA en endpoint administrativo de sincronización: method={}, uri={}",
                        request.getMethod(), sanitizeForLog(requestUri));
                writeJsonError(
                        response,
                        HttpStatus.FORBIDDEN,
                        "Acceso denegado: permisos insuficientes para ejecutar operaciones administrativas de sincronización ETL.",
                        requestUri
                );
                return;
            }

            // 5. Rate Limiting por ventana de tiempo (429 Too Many Requests)
            if (securityProperties.isRateLimitEnabled() && !tryAcquireRateLimit(request)) {
                long retryAfter = Math.max(1L, securityProperties.getRateLimitWindowSeconds());
                response.setHeader("Retry-After", String.valueOf(retryAfter));
                log.warn("Límite de tasa excedido (429 Too Many Requests): method={}, uri={}",
                        request.getMethod(), sanitizeForLog(requestUri));
                writeJsonError(
                        response,
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Demasiadas solicitudes: se ha excedido el límite de peticiones permitido por ventana de tiempo.",
                        requestUri
                );
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private boolean isAdminSyncMutationEndpoint(HttpServletRequest request) {
        String method = request.getMethod();
        String uri = request.getRequestURI();
        return "POST".equalsIgnoreCase(method)
                && uri != null
                && uri.startsWith("/api/microservicios/sync-tickets");
    }

    private boolean isAuthorizedForAdminSync(HttpServletRequest request, String providedApiKey) {
        String userRole = request.getHeader(USER_ROLE_HEADER);
        if (userRole == null || userRole.isBlank()) {
            return false;
        }
        String normalizedRole = userRole.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_ADMIN_ROLES.contains(normalizedRole)) {
            return false;
        }

        String configuredAdminKey = securityProperties.getAdminApiKey();
        if (securityProperties.isApiKeyEnabled()
                && configuredAdminKey != null
                && !configuredAdminKey.isBlank()) {
            return isValidApiKey(providedApiKey, configuredAdminKey);
        }

        return true;
    }

    private boolean tryAcquireRateLimit(HttpServletRequest request) {
        int maxRequests = securityProperties.getMaxRequestsPerWindow();
        if (maxRequests <= 0) {
            return true;
        }
        long windowMillis = Math.max(1L, securityProperties.getRateLimitWindowSeconds()) * 1000L;
        long now = System.currentTimeMillis();

        if (rateLimitBuckets.size() >= MAX_RATE_LIMIT_BUCKETS) {
            rateLimitBuckets.entrySet().removeIf(entry -> now - entry.getValue().windowStartMillis >= windowMillis);
            if (rateLimitBuckets.size() >= MAX_RATE_LIMIT_BUCKETS) {
                rateLimitBuckets.clear();
            }
        }

        String clientKey = resolveClientKey(request);
        WindowCounter counter = rateLimitBuckets.compute(clientKey, (key, existing) -> {
            if (existing == null || (now - existing.windowStartMillis) >= windowMillis) {
                return new WindowCounter(now, new AtomicInteger(1));
            }
            existing.count.incrementAndGet();
            return existing;
        });

        return counter.count.get() <= maxRequests;
    }

    private String resolveClientKey(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
        String uri = request.getRequestURI() != null ? request.getRequestURI() : "";
        String group = uri.startsWith("/api/microservicios/sync-tickets") ? "SYNC" : "RESERVA";
        return remoteAddr + ":" + group;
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

    private void writeJsonError(
            HttpServletResponse response,
            HttpStatus httpStatus,
            String message,
            String requestUri) throws IOException {
        int status = httpStatus.value();
        String title = escapeJson(httpStatus.getReasonPhrase());
        String safeMessage = escapeJson(message);
        String safeInstance = escapeJson((requestUri != null && !requestUri.isBlank()) ? requestUri : "about:blank");
        String timestamp = escapeJson(OffsetDateTime.now().toString());

        response.setStatus(status);
        response.setContentType("application/problem+json;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String json = String.format(
                "{\"success\":false,\"message\":\"%s\",\"data\":null,\"type\":\"urn:problem-type:%d\",\"title\":\"%s\",\"status\":%d,\"detail\":\"%s\",\"instance\":\"%s\",\"timestamp\":\"%s\",\"error\":\"%s\",\"path\":\"%s\"}",
                safeMessage, status, title, status, safeMessage, safeInstance, timestamp, title, safeInstance
        );
        response.getWriter().write(json);
    }

    private String sanitizeForLog(String value) {
        if (value == null) {
            return "";
        }
        String sanitized = value.replaceAll("[\\r\\n\\t\\f\\u0000-\\u001F\\u007F]+", "_");
        return sanitized.length() > 100 ? sanitized.substring(0, 100) : sanitized;
    }

    private String escapeJson(String input) {
        if (input == null) {
            return "";
        }
        return input
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "")
                .replace("\n", "");
    }

    private static final class WindowCounter {
        private final long windowStartMillis;
        private final AtomicInteger count;

        private WindowCounter(long windowStartMillis, AtomicInteger count) {
            this.windowStartMillis = windowStartMillis;
            this.count = count;
        }
    }
}
