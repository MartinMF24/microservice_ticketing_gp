package com.uade.microservices.ticketing.dto.response;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * DTO con el resultado de la liberación (compensación) de entradas en el servicio legado SOAP.
 */
public record LiberacionEntradaResponseDto(
        String codigoConfirmacion,
        UUID idEntrada,
        UUID idEvento,
        String codigoEvento,
        String carrera,
        String nombreTribuna,
        String tipo,
        int cantidadLiberada,
        String estado,
        String mensaje,
        OffsetDateTime timestamp
) {
}
