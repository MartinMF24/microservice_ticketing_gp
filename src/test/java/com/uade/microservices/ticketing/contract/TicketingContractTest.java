package com.uade.microservices.ticketing.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.uade.microservices.ticketing.controller.TicketingReservationController;
import com.uade.microservices.ticketing.dto.response.LiberacionEntradaResponseDto;
import com.uade.microservices.ticketing.service.TicketingReservationService;
import com.uade.microservices.ticketing.shared.exception.GlobalExceptionHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class TicketingContractTest {

    @Test
    @DisplayName("Contrato OpenAPI: docs/openapi.yaml existe y documenta endpoints, cabeceras y RFC 9457")
    void openApiContractExistsAndDefinesRequiredPaths() throws Exception {
        Path openApiPath = Path.of("docs/openapi.yaml");
        assertThat(openApiPath).exists();

        String content = Files.readString(openApiPath, StandardCharsets.UTF_8);
        assertThat(content)
                .contains("openapi: 3.0.3")
                .contains("/api/microservicios/tickets/reservar")
                .contains("/api/microservicios/tickets/liberar")
                .contains("/api/microservicios/sync-tickets/all")
                .contains("/api/microservicios/sync-tickets/{codigoEvento}")
                .contains("/actuator/health")
                .contains("X-API-Key")
                .contains("X-User-Role")
                .contains("Idempotency-Key")
                .contains("urn:problem-type:");
    }

    @Test
    @DisplayName("Contrato WSDL: src/main/resources/wsdl/ticketing.wsdl existe y declara todas las operaciones SOAP")
    void wsdlContractExistsAndDeclaresAllOperations() throws Exception {
        Path wsdlPath = Path.of("src/main/resources/wsdl/ticketing.wsdl");
        assertThat(wsdlPath).exists();

        String wsdl = Files.readString(wsdlPath, StandardCharsets.UTF_8);
        assertThat(wsdl)
                .contains("consultarDisponibilidad")
                .contains("reservarEntradas")
                .contains("liberarEntradas")
                .contains("SinStockFault");
    }

    @Test
    @DisplayName("Contrato REST: /liberar cumple ApiResponse en éxito y RFC 9457 en error")
    void restEndpointsConformToApiResponseAndRfc9457() throws Exception {
        TicketingReservationService service = mock(TicketingReservationService.class);
        TicketingReservationController controller = new TicketingReservationController(service);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        UUID idEntrada = UUID.fromString("55555555-0000-4000-8000-000000000003");
        UUID idEvento = UUID.fromString("992ae124-3d59-4adb-9fd2-f0e825c605e8");

        when(service.liberar(eq(idEntrada), eq(2))).thenReturn(new LiberacionEntradaResponseDto(
                "REL-10203", idEntrada, idEvento, "F1-2026-MAD", "Madrid",
                "Paddock Club Madrid", "VIP", 2, "RELEASED", "OK", OffsetDateTime.now()));

        String validBody = """
                {"idEntrada": "55555555-0000-4000-8000-000000000003", "cantidad": 2}
                """;

        mockMvc.perform(post("/api/microservicios/tickets/liberar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.estado").value("RELEASED"))
                .andExpect(jsonPath("$.data.timestamp").exists());

        String invalidBody = """
                {"idEntrada": "55555555-0000-4000-8000-000000000003", "cantidad": 0}
                """;

        mockMvc.perform(post("/api/microservicios/tickets/liberar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.type").value("urn:problem-type:400"))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.instance").value("/api/microservicios/tickets/liberar"));
    }
}
