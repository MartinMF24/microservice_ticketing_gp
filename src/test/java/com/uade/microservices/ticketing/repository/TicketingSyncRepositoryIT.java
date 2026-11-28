package com.uade.microservices.ticketing.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.uade.microservices.ticketing.model.Circuito;
import com.uade.microservices.ticketing.model.Ciudad;
import com.uade.microservices.ticketing.model.EntradaGrada;
import com.uade.microservices.ticketing.model.EventoF1;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
class TicketingSyncRepositoryIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine")
            .withDatabaseName("ticketing_it_db")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    }

    @Autowired
    private CiudadRepository ciudadRepository;

    @Autowired
    private CircuitoRepository circuitoRepository;

    @Autowired
    private EventoF1Repository eventoF1Repository;

    @Autowired
    private EntradaGradaRepository entradaGradaRepository;

    @Test
    @DisplayName("Testcontainers PostgreSQL 17: persistencia y upsert real de Ciudad, Circuito, EventoF1 y EntradaGrada")
    void shouldPersistAndUpsertTicketingEntitiesInPostgres() {
        Ciudad ciudad = new Ciudad();
        ciudad.setNombre("Madrid");
        Ciudad savedCiudad = ciudadRepository.saveAndFlush(ciudad);
        assertThat(savedCiudad.getIdCiudad()).isNotNull();

        Circuito circuito = new Circuito();
        circuito.setNombre("Circuito IFEMA Madrid");
        circuito.setIdCiudad(savedCiudad.getIdCiudad());
        Circuito savedCircuito = circuitoRepository.saveAndFlush(circuito);
        assertThat(savedCircuito.getIdCircuito()).isNotNull();

        EventoF1 evento = new EventoF1();
        evento.setTemporada(2026);
        evento.setFechaInicio(LocalDate.of(2026, 9, 11));
        evento.setFechaFin(LocalDate.of(2026, 9, 13));
        evento.setEstado("Activo");
        evento.setIdCircuito(savedCircuito.getIdCircuito());
        EventoF1 savedEvento = eventoF1Repository.saveAndFlush(evento);
        assertThat(savedEvento.getIdEvento()).isNotNull();

        EntradaGrada entrada = new EntradaGrada(
                savedEvento.getIdEvento(),
                "Paddock Club Madrid",
                new BigDecimal("3500.00"),
                500,
                EntradaGrada.TIPO_VIP
        );
        EntradaGrada savedEntrada = entradaGradaRepository.saveAndFlush(entrada);
        assertThat(savedEntrada.getIdEntrada()).isNotNull();

        // Upsert (actualización de precio y stock)
        Optional<EntradaGrada> foundOpt = entradaGradaRepository
                .findByIdEventoAndNombreTribunaIgnoreCase(savedEvento.getIdEvento(), "paddock club madrid");
        assertThat(foundOpt).isPresent();

        EntradaGrada toUpdate = foundOpt.get();
        toUpdate.setPrecioUsd(new BigDecimal("3750.00"));
        toUpdate.setStockDisponible(480);
        entradaGradaRepository.saveAndFlush(toUpdate);

        EntradaGrada reloaded = entradaGradaRepository.findById(savedEntrada.getIdEntrada()).orElseThrow();
        assertThat(reloaded.getPrecioUsd()).isEqualByComparingTo("3750.00");
        assertThat(reloaded.getStockDisponible()).isEqualTo(480);
    }
}
