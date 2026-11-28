package com.uade.microservices.ticketing.service;

import com.uade.microservices.ticketing.adapter.TicketingAdapter;
import com.uade.microservices.ticketing.dto.response.TicketingSyncAllSummaryDto;
import com.uade.microservices.ticketing.dto.response.TicketingSyncResultDto;
import com.uade.microservices.ticketing.model.Circuito;
import com.uade.microservices.ticketing.model.Ciudad;
import com.uade.microservices.ticketing.model.EntradaGrada;
import com.uade.microservices.ticketing.model.EventoF1;
import com.uade.microservices.ticketing.model.GranPremioTarget;
import com.uade.microservices.ticketing.repository.EntradaGradaRepository;
import com.uade.microservices.ticketing.repository.EventoF1Repository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import soap.ticketing.f1.legacy.InventarioGrada;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketingSyncServiceTest {

    @Mock
    private TicketingClientService ticketingClientService;

    @Spy
    private TicketingAdapter ticketingAdapter = new TicketingAdapter();

    @Mock
    private EntradaGradaRepository entradaGradaRepository;

    @Mock
    private EventoF1Repository eventoF1Repository;

    @InjectMocks
    private TicketingSyncService ticketingSyncService;

    private UUID mockEventoId;
    private EventoF1 mockEvento;

    @BeforeEach
    void setUp() {
        mockEventoId = UUID.randomUUID();

        Ciudad ciudad = new Ciudad(UUID.randomUUID(), "Madrid");
        Circuito circuito = new Circuito(UUID.randomUUID(), "Circuito de Madrid", ciudad.getIdCiudad());
        circuito.setCiudad(ciudad);

        mockEvento = new EventoF1(
                mockEventoId,
                2026,
                LocalDate.of(2026, 9, 11),
                LocalDate.of(2026, 9, 13),
                "Proximo",
                circuito.getIdCircuito()
        );
        mockEvento.setCircuito(circuito);
    }

    @Test
    @DisplayName("Lógica Upsert: Si la entrada no existe en BD, debe insertarla (entradasCreadas = 1)")
    void shouldInsertWhenEntradaDoesNotExist() {
        String codigoEvento = "F1-2026-MAD";

        InventarioGrada gradaRaw = new InventarioGrada();
        gradaRaw.setCodigoEvento(codigoEvento);
        gradaRaw.setCarrera("Madrid");
        gradaRaw.setTribuna("Tribuna Principal");
        gradaRaw.setCategoria("Premium");
        gradaRaw.setPrecioUsd(new BigDecimal("1200.00"));
        gradaRaw.setStock(2500);

        when(ticketingClientService.extractEntradas(codigoEvento)).thenReturn(List.of(gradaRaw));
        when(eventoF1Repository.findByTemporadaWithCircuitoAndCiudad(2026)).thenReturn(List.of(mockEvento));
        when(entradaGradaRepository.findByIdEventoAndNombreTribunaIgnoreCase(eq(mockEventoId), eq("Tribuna Principal")))
                .thenReturn(Optional.empty());

        when(entradaGradaRepository.save(any(EntradaGrada.class))).thenAnswer(invocation -> {
            EntradaGrada e = invocation.getArgument(0);
            e.setIdEntrada(UUID.randomUUID());
            return e;
        });

        TicketingSyncResultDto result = ticketingSyncService.syncTicketsByEvent(codigoEvento);

        assertNotNull(result);
        assertEquals(1, result.entradasCreadas());
        assertEquals(0, result.entradasActualizadas());
        assertEquals("SUCCESS", result.estado());
        assertEquals(EntradaGrada.TIPO_ASIENTO_NUMERADO, result.entradas().get(0).tipo());

        verify(entradaGradaRepository, times(1)).save(any(EntradaGrada.class));
    }

    @Test
    @DisplayName("Lógica Upsert: Si la entrada ya existe en BD, debe actualizar precio y stock (entradasActualizadas = 1)")
    void shouldUpdateWhenEntradaAlreadyExists() {
        String codigoEvento = "F1-2026-MAD";

        InventarioGrada gradaRaw = new InventarioGrada();
        gradaRaw.setCodigoEvento(codigoEvento);
        gradaRaw.setCarrera("Madrid");
        gradaRaw.setTribuna("Tribuna Principal");
        gradaRaw.setCategoria("Premium");
        gradaRaw.setPrecioUsd(new BigDecimal("1350.00")); // Nuevo precio
        gradaRaw.setStock(1800);                          // Nuevo stock

        EntradaGrada entradaExistente = new EntradaGrada(
                mockEventoId,
                "Tribuna Principal",
                new BigDecimal("1200.00"),
                2500,
                "Asiento Numerado"
        );
        entradaExistente.setIdEntrada(UUID.randomUUID());

        when(ticketingClientService.extractEntradas(codigoEvento)).thenReturn(List.of(gradaRaw));
        when(eventoF1Repository.findByTemporadaWithCircuitoAndCiudad(2026)).thenReturn(List.of(mockEvento));
        when(entradaGradaRepository.findByIdEventoAndNombreTribunaIgnoreCase(eq(mockEventoId), eq("Tribuna Principal")))
                .thenReturn(Optional.of(entradaExistente));

        when(entradaGradaRepository.save(any(EntradaGrada.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TicketingSyncResultDto result = ticketingSyncService.syncTicketsByEvent(codigoEvento);

        assertNotNull(result);
        assertEquals(0, result.entradasCreadas());
        assertEquals(1, result.entradasActualizadas());
        assertEquals("SUCCESS", result.estado());

        // Verificar que los campos fueron actualizados en la entidad existente
        assertEquals(new BigDecimal("1350.00"), entradaExistente.getPrecioUsd());
        assertEquals(1800, entradaExistente.getStockDisponible());
    }

    @Test
    @DisplayName("Resolución de Evento: Debe resolver el UUID por coincidencia de nombre de ciudad/circuito en Supabase")
    void shouldResolveEventoIdFromDatabase() {
        when(eventoF1Repository.findByTemporadaWithCircuitoAndCiudad(2026)).thenReturn(List.of(mockEvento));

        UUID resolvedId = ticketingSyncService.resolveEventoId("F1-2026-MAD", List.of());

        assertEquals(mockEventoId, resolvedId);
        verify(eventoF1Repository, times(1)).findByTemporadaWithCircuitoAndCiudad(2026);
    }

    @Test
    @DisplayName("Resolución de Evento: Silverstone (F1-2027-SIL) no debe colisionar con Suzuka/Japón")
    void shouldResolveSilverstoneCorrectlyWithoutMatchingSuzuka() {
        UUID suzukaEventoId = UUID.fromString("a63a9d28-66c4-474b-bd18-7af4153742a8");
        Ciudad ciudadSuzuka = new Ciudad(UUID.randomUUID(), "Suzuka");
        Circuito circuitoSuzuka = new Circuito(UUID.randomUUID(), "Suzuka International Racing Course", ciudadSuzuka.getIdCiudad());
        circuitoSuzuka.setCiudad(ciudadSuzuka);
        EventoF1 eventoSuzuka = new EventoF1(suzukaEventoId, 2027, LocalDate.of(2027, 4, 11), LocalDate.of(2027, 4, 13), "Proximo", circuitoSuzuka.getIdCircuito());
        eventoSuzuka.setCircuito(circuitoSuzuka);

        UUID silverstoneEventoId = UUID.fromString("6a75b6a1-685a-40f5-a5d2-a94f7365d1a4");
        Ciudad ciudadSilverstone = new Ciudad(UUID.randomUUID(), "Silverstone");
        Circuito circuitoSilverstone = new Circuito(UUID.randomUUID(), "Silverstone Circuit", ciudadSilverstone.getIdCiudad());
        circuitoSilverstone.setCiudad(ciudadSilverstone);
        EventoF1 eventoSilverstone = new EventoF1(silverstoneEventoId, 2027, LocalDate.of(2027, 7, 4), LocalDate.of(2027, 7, 6), "Proximo", circuitoSilverstone.getIdCircuito());
        eventoSilverstone.setCircuito(circuitoSilverstone);

        // Se configuran ambos eventos en la temporada 2027, con Suzuka primero en la lista
        when(eventoF1Repository.findByTemporadaWithCircuitoAndCiudad(2027))
                .thenReturn(List.of(eventoSuzuka, eventoSilverstone));

        UUID resolvedId = ticketingSyncService.resolveEventoId("F1-2027-SIL", List.of());

        assertEquals(silverstoneEventoId, resolvedId, "Silverstone debió resolverse con su propio UUID y no con el de Suzuka");
    }

    @Test
    @DisplayName("Seguridad: Debe rechazar códigos de evento maliciosos o no canónicos sin consultar SOAP ni modificar BD")
    void shouldRejectInvalidOrMaliciousEventCode() {
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> ticketingSyncService.syncTicketsByEvent("F1-2026-MAD-INJECTION")
        );
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> ticketingSyncService.syncTicketsByEvent("F1-2026-MAD' OR '1'='1")
        );
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> ticketingSyncService.syncTicketsByEvent(null)
        );
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> ticketingSyncService.syncTicketsByEvent("   ")
        );
        verify(ticketingClientService, never()).extractEntradas(any());
        verify(entradaGradaRepository, never()).save(any());
    }

    @Test
    @DisplayName("syncTicketsByEvent: cuando SOAP retorna lista vacía devuelve estado WARNING")
    void shouldReturnWarningWhenSoapReturnsEmptyList() {
        when(ticketingClientService.extractEntradas("F1-2026-MAD")).thenReturn(List.of());

        TicketingSyncResultDto result = ticketingSyncService.syncTicketsByEvent("F1-2026-MAD");

        assertEquals("WARNING", result.estado());
        assertEquals(0, result.totalEntradasExtraidas());
        verify(entradaGradaRepository, never()).save(any());
    }

    @Test
    @DisplayName("resolveEventoId: usa UUID preconfigurado si existsById retorna true, o búsqueda global y fallback")
    void shouldResolveEventoIdViaPredefinedGlobalAndFallback() {
        UUID madridId = GranPremioTarget.MADRID.getEventoId();
        when(eventoF1Repository.existsById(madridId)).thenReturn(true);
        assertEquals(madridId, ticketingSyncService.resolveEventoId("F1-2026-MAD", List.of()));

        // Búsqueda global cuando temporada no tiene resultados
        when(eventoF1Repository.existsById(madridId)).thenReturn(false);
        when(eventoF1Repository.findByTemporadaWithCircuitoAndCiudad(2026)).thenReturn(List.of());
        when(eventoF1Repository.findAllWithCircuitoAndCiudad()).thenReturn(List.of(mockEvento));
        assertEquals(mockEventoId, ticketingSyncService.resolveEventoId("F1-2026-MAD", List.of()));

        // Fallback a UUID del catálogo cuando tampoco está en búsqueda global
        when(eventoF1Repository.findAllWithCircuitoAndCiudad()).thenReturn(List.of());
        assertEquals(madridId, ticketingSyncService.resolveEventoId("F1-2026-MAD", List.of()));
    }

    @Test
    @DisplayName("resolveEventoId: lanza IllegalStateException para evento canónico desconocido sin registro en BD")
    void shouldThrowIllegalStateWhenUnknownCanonicalEventNotInDb() {
        when(eventoF1Repository.findByTemporadaWithCircuitoAndCiudad(2029)).thenReturn(List.of());
        when(eventoF1Repository.findAllWithCircuitoAndCiudad()).thenReturn(List.of());

        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalStateException.class,
                () -> ticketingSyncService.resolveEventoId("F1-2029-XYZ", List.of())
        );
    }

    @Test
    @DisplayName("syncAllTickets: procesa todos los Grandes Premios aislando fallos y warnings")
    void shouldSyncAllTicketsWithFaultIsolation() {
        InventarioGrada grada = new InventarioGrada();
        grada.setCodigoEvento("F1-2026-MAD");
        grada.setCarrera("Madrid");
        grada.setTribuna("Pelouse");
        grada.setCategoria("General");
        grada.setPrecioUsd(new BigDecimal("200.00"));
        grada.setStock(1000);

        when(ticketingClientService.extractEntradas(any())).thenAnswer(inv -> {
            String code = inv.getArgument(0);
            if ("F1-2026-MAD".equals(code)) {
                return List.of(grada);
            }
            if ("F1-2026-BAK".equals(code)) {
                throw new RuntimeException("Simulated SOAP failure");
            }
            return List.of();
        });
        when(eventoF1Repository.existsById(GranPremioTarget.MADRID.getEventoId())).thenReturn(true);
        when(entradaGradaRepository.findByIdEventoAndNombreTribunaIgnoreCase(any(), any())).thenReturn(Optional.empty());
        when(entradaGradaRepository.save(any(EntradaGrada.class))).thenAnswer(inv -> {
            EntradaGrada e = inv.getArgument(0);
            e.setIdEntrada(UUID.randomUUID());
            return e;
        });

        TicketingSyncAllSummaryDto summary = ticketingSyncService.syncAllTickets();

        assertEquals(GranPremioTarget.values().length, summary.totalEventosProcesados());
        assertEquals(1, summary.eventosExitosos());
        assertEquals(GranPremioTarget.values().length - 1, summary.eventosConError());
        assertEquals(1, summary.totalEntradasCreadas());
    }
}
