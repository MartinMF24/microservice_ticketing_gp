package com.uade.microservices.ticketing.security;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.uade.microservices.ticketing.config.TicketingSecurityFilter;
import com.uade.microservices.ticketing.config.TicketingSecurityProperties;
import com.uade.microservices.ticketing.controller.HomeController;
import com.uade.microservices.ticketing.controller.TicketingReservationController;
import com.uade.microservices.ticketing.controller.TicketingSyncController;
import com.uade.microservices.ticketing.dto.response.ReservaEntradaResponseDto;
import com.uade.microservices.ticketing.dto.response.TicketingSyncAllSummaryDto;
import com.uade.microservices.ticketing.dto.response.TicketingSyncResultDto;
import com.uade.microservices.ticketing.service.TicketingReservationService;
import com.uade.microservices.ticketing.service.TicketingSyncService;
import com.uade.microservices.ticketing.shared.exception.GlobalExceptionHandler;
import jakarta.xml.ws.WebServiceException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Suite integral de pruebas automatizadas de seguridad (OWASP API Security Top 10)
 * para todos los endpoints expuestos en microservice_ticketing_gp.
 */
@ExtendWith(MockitoExtension.class)
class TicketingEndpointSecurityTest {

    private static final String TEST_API_KEY = "sec-f1-ticketing-test-key-2026";
    private static final UUID ID_ENTRADA_MOCK = UUID.fromString("55555555-0000-4000-8000-000000000003");
    private static final UUID ID_EVENTO_MOCK = UUID.fromString("992ae124-3d59-4adb-9fd2-f0e825c605e8");

    @Mock
    private TicketingReservationService reservationService;

    @Mock
    private TicketingSyncService syncService;

    private TicketingSecurityProperties securityProperties;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        securityProperties = new TicketingSecurityProperties();
        securityProperties.setApiKeyEnabled(false);
        securityProperties.setApiKey(TEST_API_KEY);

        HomeController homeController = new HomeController();
        TicketingReservationController reservationController = new TicketingReservationController(reservationService);
        TicketingSyncController syncController = new TicketingSyncController(syncService);
        TicketingSecurityFilter securityFilter = new TicketingSecurityFilter(securityProperties);

        mockMvc = MockMvcBuilders.standaloneSetup(homeController, reservationController, syncController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(securityFilter)
                .build();
    }

    private void assertSecurityHeaders(ResultActions result) throws Exception {
        result.andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-XSS-Protection", "0"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0"))
                .andExpect(header().string("Strict-Transport-Security", "max-age=31536000; includeSubDomains"));
    }

    // =========================================================================
    // 1. Verificación de Cabeceras de Seguridad HTTP en todos los endpoints
    // =========================================================================

    @Test
    @DisplayName("OWASP API8: Todos los endpoints deben incluir cabeceras de seguridad HTTP defensivas")
    void allEndpoints_ShouldIncludeSecurityHeaders() throws Exception {
        when(syncService.syncAllTickets()).thenReturn(
                new TicketingSyncAllSummaryDto(19, 19, 0, 76, 50, 26, OffsetDateTime.now(), List.of())
        );
        when(syncService.syncTicketsByEvent("F1-2026-MAD")).thenReturn(
                new TicketingSyncResultDto("F1-2026-MAD", ID_EVENTO_MOCK, "Madrid", 2026,
                        LocalDate.of(2026, 9, 11), 4, 4, 0, "SUCCESS", "OK", OffsetDateTime.now(), List.of())
        );
        when(reservationService.reservar(eq(ID_ENTRADA_MOCK), eq(2))).thenReturn(
                new ReservaEntradaResponseDto("TKT-100", ID_ENTRADA_MOCK, ID_EVENTO_MOCK, "F1-2026-MAD",
                        "Madrid", "Tribuna Principal", "VIP", 2, new BigDecimal("1000.00"),
                        new BigDecimal("2000.00"), "SUCCESS", "OK", OffsetDateTime.now())
        );

        assertSecurityHeaders(mockMvc.perform(get("/")).andExpect(status().isOk()));
        assertSecurityHeaders(mockMvc.perform(get("/favicon.ico")).andExpect(status().isNoContent()));
        assertSecurityHeaders(mockMvc.perform(get("/api/microservicios/sync-tickets/catalog")).andExpect(status().isOk()));
        assertSecurityHeaders(mockMvc.perform(post("/api/microservicios/sync-tickets/all")
                .header("X-User-Role", "ADMIN")).andExpect(status().isOk()));
        assertSecurityHeaders(mockMvc.perform(post("/api/microservicios/sync-tickets/F1-2026-MAD")
                .header("X-User-Role", "ADMIN")).andExpect(status().isOk()));
        assertSecurityHeaders(mockMvc.perform(post("/api/microservicios/tickets/reservar")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"idEntrada\":\"55555555-0000-4000-8000-000000000003\",\"cantidad\":2}"))
                .andExpect(status().isOk()));
    }

    // =========================================================================
    // 2. Autenticación y Autorización mediante X-API-Key
    // =========================================================================

    @Test
    @DisplayName("OWASP API2: Endpoints protegidos deben rechazar peticiones sin X-API-Key con 401 cuando apiKeyEnabled=true")
    void protectedEndpoints_WithoutApiKey_ShouldReturn401() throws Exception {
        securityProperties.setApiKeyEnabled(true);

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idEntrada\":\"55555555-0000-4000-8000-000000000003\",\"cantidad\":1}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("No autorizado: API Key inválida o ausente."));

        mockMvc.perform(post("/api/microservicios/sync-tickets/all"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(post("/api/microservicios/sync-tickets/F1-2026-MAD"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(get("/api/microservicios/sync-tickets/catalog"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        verify(reservationService, never()).reservar(any(), anyInt());
        verify(syncService, never()).syncAllTickets();
        verify(syncService, never()).syncTicketsByEvent(anyString());
    }

    @Test
    @DisplayName("OWASP API2: Endpoints protegidos deben rechazar X-API-Key incorrecta con 401")
    void protectedEndpoints_WithInvalidApiKey_ShouldReturn401() throws Exception {
        securityProperties.setApiKeyEnabled(true);

        mockMvc.perform(post("/api/microservicios/sync-tickets/all")
                        .header("X-API-Key", "clave-falsa-atacante"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(post("/api/microservicios/sync-tickets/F1-2026-MAD")
                        .header("X-API-Key", "clave-falsa-atacante"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(get("/api/microservicios/sync-tickets/catalog")
                        .header("X-API-Key", "   "))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        verify(syncService, never()).syncAllTickets();
        verify(syncService, never()).syncTicketsByEvent(anyString());
    }

    @Test
    @DisplayName("OWASP API2: Endpoints protegidos deben permitir acceso con X-API-Key válida y mantener públicos GET / y /favicon.ico")
    void protectedEndpoints_WithValidApiKey_AndPublicEndpoints_ShouldSucceed() throws Exception {
        securityProperties.setApiKeyEnabled(true);

        when(syncService.syncAllTickets()).thenReturn(
                new TicketingSyncAllSummaryDto(19, 19, 0, 76, 50, 26, OffsetDateTime.now(), List.of())
        );
        when(syncService.syncTicketsByEvent("F1-2026-MAD")).thenReturn(
                new TicketingSyncResultDto("F1-2026-MAD", ID_EVENTO_MOCK, "Madrid", 2026,
                        LocalDate.of(2026, 9, 11), 4, 4, 0, "SUCCESS", "OK", OffsetDateTime.now(), List.of())
        );
        when(reservationService.reservar(eq(ID_ENTRADA_MOCK), eq(1))).thenReturn(
                new ReservaEntradaResponseDto("TKT-200", ID_ENTRADA_MOCK, ID_EVENTO_MOCK, "F1-2026-MAD",
                        "Madrid", "Tribuna Principal", "VIP", 1, new BigDecimal("1000.00"),
                        new BigDecimal("1000.00"), "SUCCESS", "OK", OffsetDateTime.now())
        );

        // Públicos sin API Key
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/favicon.ico"))
                .andExpect(status().isNoContent());

        mockMvc.perform(options("/api/microservicios/tickets/reservar"))
                .andExpect(status().isOk());

        // Protegidos con API Key válida
        mockMvc.perform(get("/api/microservicios/sync-tickets/catalog")
                        .header("X-API-Key", TEST_API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(post("/api/microservicios/sync-tickets/all")
                        .header("X-API-Key", TEST_API_KEY)
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(post("/api/microservicios/sync-tickets/F1-2026-MAD")
                        .header("X-API-Key", TEST_API_KEY)
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .header("X-API-Key", TEST_API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idEntrada\":\"55555555-0000-4000-8000-000000000003\",\"cantidad\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    // =========================================================================
    // 3. Prevención de Inyecciones, Path Traversal y Payloads Maliciosos
    // =========================================================================

    @Test
    @DisplayName("OWASP API8: Debe bloquear Path Traversal y Null Byte Injection en la URI con 400 Bad Request")
    void filter_ShouldBlockPathTraversalAndNullByteInUri() throws Exception {
        mockMvc.perform(post(URI.create("/api/microservicios/sync-tickets/..%2F..%2Fetc%2Fpasswd")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(post(URI.create("/api/microservicios/sync-tickets/%2e%2e%2fsecret")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(post(URI.create("/api/microservicios/sync-tickets/F1-2026-MAD%00.json")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verify(syncService, never()).syncTicketsByEvent(anyString());
    }

    @Test
    @DisplayName("OWASP API8: Debe rechazar SQL Injection y Command Injection en codigoEvento sin invocar al servicio")
    void syncTicketsByEvent_ShouldBlockSqlAndCommandInjection() throws Exception {
        List<String> maliciousPayloads = List.of(
                "' OR 1=1--",
                "F1-2026-MAD; DROP TABLE entradas_gradas;--",
                "$(whoami)",
                "<script>alert(1)</script>"
        );

        for (String payload : maliciousPayloads) {
            mockMvc.perform(post("/api/microservicios/sync-tickets/{codigoEvento}", payload)
                            .header("X-User-Role", "ADMIN")
                            .contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));
        }

        verify(syncService, never()).syncTicketsByEvent(anyString());
    }

    // =========================================================================
    // 4. Prevención de Fuga de Información (Information Disclosure / CWE-209)
    // =========================================================================

    @Test
    @DisplayName("CWE-209: DataIntegrityViolationException no debe filtrar nombres de tablas, constraints ni detalles SQL")
    void exceptionHandler_ShouldNotLeakDatabaseConstraintDetails() throws Exception {
        DataIntegrityViolationException dbEx = new DataIntegrityViolationException(
                "could not execute statement",
                new RuntimeException("ERROR: new row for relation \"entradas_gradas\" violates check constraint \"entradas_gradas_tipo_check\"")
        );
        when(syncService.syncTicketsByEvent("F1-2026-MAD")).thenThrow(dbEx);

        mockMvc.perform(post("/api/microservicios/sync-tickets/F1-2026-MAD")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message", not(containsString("entradas_gradas_tipo_check"))))
                .andExpect(jsonPath("$.message", not(containsString("relation"))))
                .andExpect(jsonPath("$.message").value("Error de integridad de datos: la operación viola una restricción de la base de datos."));
    }

    @Test
    @DisplayName("CWE-209: CannotCreateTransactionException no debe filtrar puertos de Supavisor (6543/5432) ni topología")
    void exceptionHandler_ShouldNotLeakDatabaseTopologyOrPorts() throws Exception {
        CannotCreateTransactionException txEx = new CannotCreateTransactionException(
                "Could not open JPA EntityManager for transaction; host db.supabase.co:6543 refused connection"
        );
        when(syncService.syncAllTickets()).thenThrow(txEx);

        mockMvc.perform(post("/api/microservicios/sync-tickets/all")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message", not(containsString("6543"))))
                .andExpect(jsonPath("$.message", not(containsString("5432"))))
                .andExpect(jsonPath("$.message", not(containsString("db.supabase.co"))))
                .andExpect(jsonPath("$.message").value("Servicio de base de datos temporalmente no disponible. Intente nuevamente más tarde."));
    }

    @Test
    @DisplayName("CWE-209: Excepciones genéricas no deben exponer rutas internas ni mensajes crudos en errores 500")
    void exceptionHandler_ShouldNotLeakInternalPathsOn500() throws Exception {
        when(reservationService.reservar(eq(ID_ENTRADA_MOCK), eq(1)))
                .thenThrow(new RuntimeException("Error crítico en /app/secret/config.yml: password=supersecret"));

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idEntrada\":\"55555555-0000-4000-8000-000000000003\",\"cantidad\":1}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message", not(containsString("/app/secret/config.yml"))))
                .andExpect(jsonPath("$.message", not(containsString("supersecret"))))
                .andExpect(jsonPath("$.message").value("Ha ocurrido un error interno procesando la solicitud."));
    }

    @Test
    @DisplayName("CWE-209: WebServiceException no debe filtrar URLs internas ni nombres de variables de entorno")
    void exceptionHandler_ShouldNotLeakInternalSoapUrls() throws Exception {
        when(syncService.syncTicketsByEvent("F1-2026-MAD"))
                .thenThrow(new WebServiceException("Failed to access WSDL at http://internal-soap-host:8080/ws/ticketing.wsdl"));

        mockMvc.perform(post("/api/microservicios/sync-tickets/F1-2026-MAD")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message", not(containsString("internal-soap-host"))))
                .andExpect(jsonPath("$.message", not(containsString("TICKETING_WSDL_URL"))))
                .andExpect(jsonPath("$.message").value("Error de comunicación con el servicio externo de ticketing."))
                .andExpect(jsonPath("$.type").value("urn:problem-type:502"))
                .andExpect(jsonPath("$.title").value("Bad Gateway"))
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.detail").value("Error de comunicación con el servicio externo de ticketing."))
                .andExpect(jsonPath("$.instance").value("/api/microservicios/sync-tickets/F1-2026-MAD"));
    }

    // =========================================================================
    // 5. Autorización a Nivel de Función - BFLA (403 Forbidden)
    // =========================================================================

    @Test
    @DisplayName("OWASP API5 (BFLA): Endpoints administrativos de sincronización deben rechazar rol USER/CLIENT con 403 Forbidden")
    void adminSyncEndpoints_WithNonAdminRoleHeader_ShouldReturn403() throws Exception {
        securityProperties.setApiKeyEnabled(true);

        mockMvc.perform(post("/api/microservicios/sync-tickets/all")
                        .header("X-API-Key", TEST_API_KEY)
                        .header("X-User-Role", "USER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.title").value("Forbidden"))
                .andExpect(jsonPath("$.type").value("urn:problem-type:403"))
                .andExpect(jsonPath("$.instance").value("/api/microservicios/sync-tickets/all"));

        mockMvc.perform(post("/api/microservicios/sync-tickets/F1-2026-MAD")
                        .header("X-API-Key", TEST_API_KEY)
                        .header("X-User-Role", "CUSTOMER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.title").value("Forbidden"));

        verify(syncService, never()).syncAllTickets();
        verify(syncService, never()).syncTicketsByEvent(anyString());
    }

    @Test
    @DisplayName("OWASP API5 (BFLA): Cuando adminApiKey está configurada, la apiKey estándar de cliente no puede ejecutar sync (403 Forbidden)")
    void adminSyncEndpoints_WithClientKeyInsteadOfAdminKey_ShouldReturn403() throws Exception {
        String adminKey = "admin-master-f1-sync-key-2026";
        securityProperties.setApiKeyEnabled(true);
        securityProperties.setAdminApiKey(adminKey);

        when(syncService.syncAllTickets()).thenReturn(
                new TicketingSyncAllSummaryDto(19, 19, 0, 76, 50, 26, OffsetDateTime.now(), List.of())
        );

        // Cliente estándar intenta ejecutar sincronización administrativa -> 403 Forbidden
        mockMvc.perform(post("/api/microservicios/sync-tickets/all")
                        .header("X-API-Key", TEST_API_KEY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.title").value("Forbidden"));

        verify(syncService, never()).syncAllTickets();

        // Administrador con clave administrativa y rol ADMIN -> 200 OK
        mockMvc.perform(post("/api/microservicios/sync-tickets/all")
                        .header("X-API-Key", adminKey)
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @DisplayName("OWASP API5 (BFLA deny-by-default): POST /sync-tickets/all sin X-User-Role debe devolver 403 y application/problem+json incluso con adminApiKey válida")
    void adminSyncEndpoints_WithoutUserRoleHeader_ShouldReturn403ProblemJson() throws Exception {
        String adminKey = "admin-master-f1-sync-key-2026";
        securityProperties.setApiKeyEnabled(true);
        securityProperties.setAdminApiKey(adminKey);

        mockMvc.perform(post("/api/microservicios/sync-tickets/all")
                        .header("X-API-Key", adminKey))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.type").value("urn:problem-type:403"));

        verify(syncService, never()).syncAllTickets();
    }

    // =========================================================================
    // 6. Rate Limiting (429 Too Many Requests) y Problem Details (RFC 9457)
    // =========================================================================

    @Test
    @DisplayName("OWASP API4: Debe bloquear ráfagas excesivas con 429 Too Many Requests y cabecera Retry-After")
    void rateLimiting_WhenExceedingMaxRequests_ShouldReturn429WithRetryAfter() throws Exception {
        securityProperties.setRateLimitEnabled(true);
        securityProperties.setMaxRequestsPerWindow(3);
        securityProperties.setRateLimitWindowSeconds(45);

        when(reservationService.reservar(eq(ID_ENTRADA_MOCK), eq(1))).thenReturn(
                new ReservaEntradaResponseDto("TKT-300", ID_ENTRADA_MOCK, ID_EVENTO_MOCK, "F1-2026-MAD",
                        "Madrid", "Tribuna Principal", "VIP", 1, new BigDecimal("1000.00"),
                        new BigDecimal("1000.00"), "SUCCESS", "OK", OffsetDateTime.now())
        );

        String body = "{\"idEntrada\":\"55555555-0000-4000-8000-000000000003\",\"cantidad\":1}";

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/microservicios/tickets/reservar")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "45"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.title").value("Too Many Requests"))
                .andExpect(jsonPath("$.type").value("urn:problem-type:429"))
                .andExpect(jsonPath("$.instance").value("/api/microservicios/tickets/reservar"));
    }
}
