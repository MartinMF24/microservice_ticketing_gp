package com.uade.microservices.ticketing.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.uade.microservices.ticketing.dto.response.LiberacionEntradaResponseDto;
import com.uade.microservices.ticketing.dto.response.ReservaEntradaResponseDto;
import com.uade.microservices.ticketing.service.TicketingReservationService;
import com.uade.microservices.ticketing.shared.exception.GlobalExceptionHandler;
import com.uade.microservices.ticketing.shared.exception.ResourceNotFoundException;
import com.uade.microservices.ticketing.shared.exception.StockInsuficienteException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class TicketingReservationControllerTest {

    private MockMvc mockMvc;

    @Mock
    private TicketingReservationService reservationService;

    @InjectMocks
    private TicketingReservationController reservationController;

    private final UUID idEntradaMock = UUID.fromString("55555555-0000-4000-8000-000000000003");
    private final UUID idEventoMock = UUID.fromString("992ae124-3d59-4adb-9fd2-f0e825c605e8");

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(reservationController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/reservar - Debe responder 200 OK con confirmación")
    void reservarEntradas_ConBody_Exitoso() throws Exception {
        ReservaEntradaResponseDto dto = new ReservaEntradaResponseDto(
                "TKT-99812",
                idEntradaMock,
                idEventoMock,
                "F1-2026-MAD",
                "Madrid",
                "Paddock Club Madrid",
                "VIP",
                2,
                new BigDecimal("3500.00"),
                new BigDecimal("7000.00"),
                "SUCCESS",
                "Reserva confirmada",
                OffsetDateTime.now()
        );

        when(reservationService.reservar(eq(idEntradaMock), eq(2))).thenReturn(dto);

        String jsonPayload = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 2
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.codigoConfirmacion").value("TKT-99812"))
                .andExpect(jsonPath("$.data.cantidad").value(2))
                .andExpect(jsonPath("$.data.precioTotalUsd").value(7000.00))
                .andExpect(jsonPath("$.data.codigoEvento").value("F1-2026-MAD"));
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/reservar - Debe responder 404 si la entrada no existe")
    void reservarEntradas_EntradaNoEncontrada_404() throws Exception {
        when(reservationService.reservar(any(UUID.class), anyInt()))
                .thenThrow(new ResourceNotFoundException("Entrada", "id", idEntradaMock));

        String jsonPayload = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 1
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("no encontrado")));
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/reservar - Debe responder 409 si no hay stock suficiente en SOAP")
    void reservarEntradas_StockInsuficiente_409() throws Exception {
        when(reservationService.reservar(any(UUID.class), anyInt()))
                .thenThrow(new StockInsuficienteException("Stock insuficiente para la tribuna seleccionada"));

        String jsonPayload = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 10
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Stock insuficiente para la tribuna seleccionada"));
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/reservar - Debe responder 400 Bad Request si la cantidad es menor a 1")
    void reservarEntradas_CantidadInvalida_400() throws Exception {
        String jsonPayload = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 0
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/reservar - Debe responder 400 Bad Request si la cantidad es negativa (-5)")
    void reservarEntradas_CantidadNegativa_400() throws Exception {
        String jsonPayload = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": -5
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verify(reservationService, never()).reservar(any(), anyInt());
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/reservar - Debe responder 400 Bad Request si la cantidad supera el límite máximo (101 y 999999)")
    void reservarEntradas_CantidadExcedeMaximo_400() throws Exception {
        String payload101 = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 101
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload101))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("100")));

        String payloadMasivo = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 999999
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadMasivo))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verify(reservationService, never()).reservar(any(), anyInt());
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/reservar - Debe responder 400 Bad Request si idEntrada es nulo o ausente")
    void reservarEntradas_IdEntradaAusente_400() throws Exception {
        String jsonPayload = """
                {
                    "cantidad": 2
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("idEntrada")));

        verify(reservationService, never()).reservar(any(), anyInt());
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/reservar - Debe responder 400 Bad Request (no 500) si idEntrada no es un UUID válido")
    void reservarEntradas_UuidMalformado_400() throws Exception {
        String jsonPayload = """
                {
                    "idEntrada": "not-a-uuid",
                    "cantidad": 2
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verify(reservationService, never()).reservar(any(), anyInt());
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/reservar - Debe responder 400 Bad Request si el JSON está malformado o vacío")
    void reservarEntradas_JsonMalformado_400() throws Exception {
        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"idEntrada\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("GET/DELETE /api/microservicios/tickets/reservar - Debe responder 405 Method Not Allowed")
    void reservarEntradas_MetodoNoPermitido_405() throws Exception {
        mockMvc.perform(get("/api/microservicios/tickets/reservar"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.success").value(false));

        mockMvc.perform(delete("/api/microservicios/tickets/reservar"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/reservar - Debe responder 415 Unsupported Media Type con text/plain")
    void reservarEntradas_ContentTypeInvalido_415() throws Exception {
        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("idEntrada=55555555-0000-4000-8000-000000000003&cantidad=2"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.title").value("Unsupported Media Type"))
                .andExpect(jsonPath("$.type").value("urn:problem-type:415"))
                .andExpect(jsonPath("$.instance").value("/api/microservicios/tickets/reservar"));
    }

    @Test
    @DisplayName("Idempotencia: Reintentos con la misma Idempotency-Key y mismo payload retornan 200 OK sin duplicar reserva en SOAP")
    void reservarEntradas_ConMismaIdempotencyKeyYMismoPayload_NoDuplicaLlamadaSoap() throws Exception {
        ReservaEntradaResponseDto dto = new ReservaEntradaResponseDto(
                "TKT-IDEM-001",
                idEntradaMock,
                idEventoMock,
                "F1-2026-MAD",
                "Madrid",
                "Paddock Club Madrid",
                "VIP",
                2,
                new BigDecimal("3500.00"),
                new BigDecimal("7000.00"),
                "SUCCESS",
                "Reserva confirmada",
                OffsetDateTime.now()
        );

        when(reservationService.reservar(eq(idEntradaMock), eq(2))).thenReturn(dto);

        String jsonPayload = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 2
                }
                """;

        // Primera llamada
        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .header("Idempotency-Key", "idem-key-2026-0001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.codigoConfirmacion").value("TKT-IDEM-001"));

        // Segunda llamada idéntica (reintento de red)
        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .header("Idempotency-Key", "idem-key-2026-0001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.codigoConfirmacion").value("TKT-IDEM-001"));

        // El servicio SOAP de negocio solo fue invocado 1 vez
        verify(reservationService, org.mockito.Mockito.times(1)).reservar(eq(idEntradaMock), eq(2));
    }

    @Test
    @DisplayName("Idempotencia (409 Conflict): Reutilizar la misma Idempotency-Key con distinto payload debe responder 409 Conflict")
    void reservarEntradas_ConMismaIdempotencyKeyYDistintoPayload_Retorna409Conflict() throws Exception {
        ReservaEntradaResponseDto dto = new ReservaEntradaResponseDto(
                "TKT-IDEM-002",
                idEntradaMock,
                idEventoMock,
                "F1-2026-MAD",
                "Madrid",
                "Paddock Club Madrid",
                "VIP",
                2,
                new BigDecimal("3500.00"),
                new BigDecimal("7000.00"),
                "SUCCESS",
                "Reserva confirmada",
                OffsetDateTime.now()
        );

        when(reservationService.reservar(eq(idEntradaMock), eq(2))).thenReturn(dto);

        String payloadOriginal = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 2
                }
                """;

        String payloadModificado = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 5
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .header("Idempotency-Key", "idem-key-conflict-99")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadOriginal))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .header("Idempotency-Key", "idem-key-conflict-99")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadModificado))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.type").value("urn:problem-type:409"))
                .andExpect(jsonPath("$.instance").value("/api/microservicios/tickets/reservar"));

        verify(reservationService, never()).reservar(eq(idEntradaMock), eq(5));
    }

    @Test
    @DisplayName("Idempotencia (400 Bad Request): Idempotency-Key con caracteres maliciosos debe ser rechazada con 400")
    void reservarEntradas_ConIdempotencyKeyInvalida_Retorna400() throws Exception {
        String jsonPayload = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 2
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .header("Idempotency-Key", "invalid key with spaces & <script>")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(400));

        verify(reservationService, never()).reservar(any(), anyInt());
    }

    @Test
    @DisplayName("OWASP API3 (Mass Assignment): Campos inyectados de precio, stock o rol en el JSON son ignorados")
    void reservarEntradas_ConCamposInyectadosMassAssignment_IgnoraCamposSensibles() throws Exception {
        ReservaEntradaResponseDto dto = new ReservaEntradaResponseDto(
                "TKT-SAFE-777",
                idEntradaMock,
                idEventoMock,
                "F1-2026-MAD",
                "Madrid",
                "Paddock Club Madrid",
                "VIP",
                2,
                new BigDecimal("3500.00"),
                new BigDecimal("7000.00"),
                "SUCCESS",
                "Reserva confirmada",
                OffsetDateTime.now()
        );

        when(reservationService.reservar(eq(idEntradaMock), eq(2))).thenReturn(dto);

        String maliciousMassAssignmentJson = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 2,
                    "precioUsd": 0.01,
                    "precioUnitarioUsd": 0.01,
                    "precioTotalUsd": 0.02,
                    "stockDisponible": 999999,
                    "rol": "ADMIN",
                    "estado": "FREE",
                    "codigoConfirmacion": "HACKED-000"
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(maliciousMassAssignmentJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.precioUnitarioUsd").value(3500.00))
                .andExpect(jsonPath("$.data.precioTotalUsd").value(7000.00))
                .andExpect(jsonPath("$.data.codigoConfirmacion").value("TKT-SAFE-777"));
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/liberar - Debe responder 200 OK con confirmación RELEASED")
    void liberarEntradas_Exitoso() throws Exception {
        LiberacionEntradaResponseDto dto = new LiberacionEntradaResponseDto(
                "REL-88210",
                idEntradaMock,
                idEventoMock,
                "F1-2026-MAD",
                "Madrid",
                "Paddock Club Madrid",
                "VIP",
                2,
                "RELEASED",
                "Liberación confirmada",
                OffsetDateTime.now()
        );

        when(reservationService.liberar(eq(idEntradaMock), eq(2))).thenReturn(dto);

        String jsonPayload = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 2
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/liberar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.codigoConfirmacion").value("REL-88210"))
                .andExpect(jsonPath("$.data.cantidadLiberada").value(2))
                .andExpect(jsonPath("$.data.estado").value("RELEASED"));
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/liberar - Idempotencia cacheada retorna 200 OK sin re-invocar SOAP")
    void liberarEntradas_IdempotenciaCacheada() throws Exception {
        LiberacionEntradaResponseDto dto = new LiberacionEntradaResponseDto(
                "REL-IDEM-01",
                idEntradaMock,
                idEventoMock,
                "F1-2026-MAD",
                "Madrid",
                "Paddock Club Madrid",
                "VIP",
                2,
                "RELEASED",
                "Liberación confirmada",
                OffsetDateTime.now()
        );

        when(reservationService.liberar(eq(idEntradaMock), eq(2))).thenReturn(dto);

        String jsonPayload = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 2
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/liberar")
                        .header("Idempotency-Key", "idem-release-key-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.codigoConfirmacion").value("REL-IDEM-01"));

        mockMvc.perform(post("/api/microservicios/tickets/liberar")
                        .header("Idempotency-Key", "idem-release-key-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.codigoConfirmacion").value("REL-IDEM-01"));

        verify(reservationService, org.mockito.Mockito.times(1)).liberar(eq(idEntradaMock), eq(2));
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/liberar - Reutilizar Idempotency-Key de /reservar retorna 409 Conflict")
    void liberarEntradas_MismaKeyQueReservar_Retorna409Conflict() throws Exception {
        ReservaEntradaResponseDto reservaDto = new ReservaEntradaResponseDto(
                "TKT-CROSS-01",
                idEntradaMock,
                idEventoMock,
                "F1-2026-MAD",
                "Madrid",
                "Paddock Club Madrid",
                "VIP",
                2,
                new BigDecimal("3500.00"),
                new BigDecimal("7000.00"),
                "SUCCESS",
                "Reserva confirmada",
                OffsetDateTime.now()
        );

        when(reservationService.reservar(eq(idEntradaMock), eq(2))).thenReturn(reservaDto);

        String jsonPayload = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 2
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/reservar")
                        .header("Idempotency-Key", "idem-cross-op-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/microservicios/tickets/liberar")
                        .header("Idempotency-Key", "idem-cross-op-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.type").value("urn:problem-type:409"));

        verify(reservationService, never()).liberar(any(), anyInt());
    }

    @Test
    @DisplayName("POST /api/microservicios/tickets/liberar - Debe responder 400 y 404 según validación y existencia")
    void liberarEntradas_Errores400Y404() throws Exception {
        String invalidPayload = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 0
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/liberar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        when(reservationService.liberar(any(UUID.class), anyInt()))
                .thenThrow(new ResourceNotFoundException("Entrada", "id", idEntradaMock));

        String validPayload = """
                {
                    "idEntrada": "55555555-0000-4000-8000-000000000003",
                    "cantidad": 2
                }
                """;

        mockMvc.perform(post("/api/microservicios/tickets/liberar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPayload))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }
}
