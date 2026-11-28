package com.uade.microservices.ticketing.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TicketingModelsTest {

    @Test
    @DisplayName("GranPremioTarget: cubre fromCodigoEvento, fromEventoId y fromEventoF1 en todos los caminos")
    void granPremioTargetLookups() {
        assertThat(GranPremioTarget.fromCodigoEvento(null)).isEmpty();
        assertThat(GranPremioTarget.fromCodigoEvento("  ")).isEmpty();
        assertThat(GranPremioTarget.fromCodigoEvento("F1-2026-MAD")).contains(GranPremioTarget.MADRID);
        assertThat(GranPremioTarget.fromCodigoEvento("MAD")).contains(GranPremioTarget.MADRID);
        assertThat(GranPremioTarget.fromCodigoEvento("MADRID")).contains(GranPremioTarget.MADRID);
        assertThat(GranPremioTarget.fromCodigoEvento("Interlagos")).contains(GranPremioTarget.SAO_PAULO);
        assertThat(GranPremioTarget.fromCodigoEvento("DESCONOCIDO")).isEmpty();

        assertThat(GranPremioTarget.fromEventoId(null)).isEmpty();
        assertThat(GranPremioTarget.fromEventoId(GranPremioTarget.MADRID.getEventoId())).contains(GranPremioTarget.MADRID);
        assertThat(GranPremioTarget.fromEventoId(UUID.randomUUID())).isEmpty();

        assertThat(GranPremioTarget.fromEventoF1(null)).isEmpty();

        EventoF1 byId = new EventoF1();
        byId.setIdEvento(GranPremioTarget.SAO_PAULO.getEventoId());
        assertThat(GranPremioTarget.fromEventoF1(byId)).contains(GranPremioTarget.SAO_PAULO);

        Ciudad ciudadAlias = new Ciudad(UUID.randomUUID(), "COTA");
        Circuito circuitoAlias = new Circuito(UUID.randomUUID(), "Circuit of the Americas", ciudadAlias.getIdCiudad());
        circuitoAlias.setCiudad(ciudadAlias);
        EventoF1 byAlias = new EventoF1(UUID.randomUUID(), 2026, LocalDate.now(), LocalDate.now(), "Activo", circuitoAlias.getIdCircuito());
        byAlias.setCircuito(circuitoAlias);
        assertThat(GranPremioTarget.fromEventoF1(byAlias)).contains(GranPremioTarget.AUSTIN);

        EventoF1 unknown = new EventoF1(UUID.randomUUID(), 2030, LocalDate.now(), LocalDate.now(), "Activo", UUID.randomUUID());
        assertThat(GranPremioTarget.fromEventoF1(unknown)).isEmpty();
    }

    @Test
    @DisplayName("Entidades JPA (Ciudad, Circuito, EventoF1, EntradaGrada): getters, setters, equals, hashCode y prePersist")
    void jpaEntitiesBehavior() {
        UUID idCiudad = UUID.randomUUID();
        UUID idPais = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        Ciudad c1 = new Ciudad(idCiudad, "Madrid", idPais, now);
        Ciudad c2 = new Ciudad();
        c2.setIdCiudad(idCiudad);
        c2.setNombre("Madrid");
        c2.setIdPais(idPais);
        c2.setCreatedAt(now);
        assertThat(c1).isEqualTo(c2).hasSameHashCodeAs(c2);
        assertThat(c1).isNotEqualTo(null).isNotEqualTo("otro");
        assertThat(c1.getIdPais()).isEqualTo(idPais);
        assertThat(c1.getCreatedAt()).isEqualTo(now);
        assertThat(c1.toString()).contains("Madrid");

        UUID idCircuito = UUID.randomUUID();
        Circuito cr1 = new Circuito(idCircuito, "IFEMA", idCiudad);
        cr1.setLongitudKm(new BigDecimal("5.474"));
        cr1.setCurvas(20);
        cr1.setVueltas(57);
        cr1.setMapaSvgUrl("https://example.com/map.svg");
        cr1.setCiudad(c1);
        cr1.setCreatedAt(now);
        Circuito cr2 = new Circuito();
        cr2.setIdCircuito(idCircuito);
        cr2.setNombre("IFEMA");
        cr2.setIdCiudad(idCiudad);
        assertThat(cr1).isEqualTo(cr2).hasSameHashCodeAs(cr2);
        assertThat(cr1).isNotEqualTo(null).isNotEqualTo("otro");
        assertThat(cr1.getLongitudKm()).isEqualByComparingTo("5.474");
        assertThat(cr1.getCurvas()).isEqualTo(20);
        assertThat(cr1.getVueltas()).isEqualTo(57);
        assertThat(cr1.getMapaSvgUrl()).contains("map.svg");
        assertThat(cr1.getIdCiudad()).isEqualTo(idCiudad);
        assertThat(cr1.getCreatedAt()).isEqualTo(now);
        assertThat(cr1.toString()).contains("IFEMA");

        UUID idEvento = UUID.randomUUID();
        EventoF1 ev1 = new EventoF1(idEvento, 2026, LocalDate.of(2026, 9, 11), LocalDate.of(2026, 9, 13), "Activo", idCircuito);
        ev1.setCreatedAt(now);
        ev1.setCircuito(cr1);
        EventoF1 ev2 = new EventoF1();
        ev2.setIdEvento(idEvento);
        ev2.setTemporada(2026);
        ev2.setFechaInicio(LocalDate.of(2026, 9, 11));
        ev2.setFechaFin(LocalDate.of(2026, 9, 13));
        ev2.setEstado("Activo");
        ev2.setIdCircuito(idCircuito);
        assertThat(ev1).isEqualTo(ev2).hasSameHashCodeAs(ev2);
        assertThat(ev1).isNotEqualTo(null).isNotEqualTo("otro");
        assertThat(ev1.getFechaInicio()).isEqualTo(LocalDate.of(2026, 9, 11));
        assertThat(ev1.getFechaFin()).isEqualTo(LocalDate.of(2026, 9, 13));
        assertThat(ev1.getEstado()).isEqualTo("Activo");
        assertThat(ev1.getIdCircuito()).isEqualTo(idCircuito);
        assertThat(ev1.getCreatedAt()).isEqualTo(now);
        assertThat(ev1.toString()).contains("2026");

        UUID idEntrada = UUID.randomUUID();
        EntradaGrada e1 = new EntradaGrada();
        e1.setIdEntrada(idEntrada);
        e1.setIdEvento(idEvento);
        e1.setNombreTribuna("Pelouse");
        e1.setPrecioUsd(new BigDecimal("200.00"));
        e1.setStockDisponible(null);
        e1.setCreatedAt(null);
        e1.prePersist();
        assertThat(e1.getStockDisponible()).isZero();
        assertThat(e1.getCreatedAt()).isNotNull();
        e1.setEvento(ev1);
        assertThat(e1.getEvento()).isEqualTo(ev1);

        EntradaGrada e2 = new EntradaGrada(idEvento, "Pelouse", new BigDecimal("200.00"), null, "General");
        e2.setIdEntrada(idEntrada);
        assertThat(e1).isEqualTo(e2).hasSameHashCodeAs(e2);
        assertThat(e1).isNotEqualTo(null).isNotEqualTo("otro");
        assertThat(e1.toString()).contains("Pelouse");
    }
}
