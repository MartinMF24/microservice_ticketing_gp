package com.uade.microservices.ticketing.controller;

import com.uade.microservices.ticketing.dto.request.ReservaEntradaRequestDto;
import com.uade.microservices.ticketing.dto.response.LiberacionEntradaResponseDto;
import com.uade.microservices.ticketing.dto.response.ReservaEntradaResponseDto;
import com.uade.microservices.ticketing.service.TicketingReservationService;
import com.uade.microservices.ticketing.shared.exception.IdempotencyConflictException;
import com.uade.microservices.ticketing.shared.response.ApiResponse;
import jakarta.validation.Valid;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controlador REST para la gestión de reservas y liberación (compensación) de entradas
 * en el sistema legado SOAP.
 * Soporta protección de idempotencia mediante la cabecera {@code Idempotency-Key}.
 */
@RestController
@RequestMapping("/api/microservicios/tickets")
public class TicketingReservationController {

    private static final Logger log = LoggerFactory.getLogger(TicketingReservationController.class);
    private static final Pattern SAFE_IDEMPOTENCY_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_.:-]{1,128}$");
    private static final int MAX_IDEMPOTENCY_CACHE_SIZE = 1000;
    private static final long IDEMPOTENCY_TTL_MILLIS = 10 * 60 * 1000L;

    private final TicketingReservationService ticketingReservationService;
    private final ConcurrentHashMap<String, IdempotencyEntry> idempotencyCache = new ConcurrentHashMap<>();

    public TicketingReservationController(TicketingReservationService ticketingReservationService) {
        this.ticketingReservationService = ticketingReservationService;
    }

    /**
     * Sobrecarga para invocaciones programáticas sin cabecera de idempotencia.
     */
    public ResponseEntity<ApiResponse<ReservaEntradaResponseDto>> reservarEntradas(ReservaEntradaRequestDto request) {
        return reservarEntradas(request, null);
    }

    /**
     * Endpoint para reservar entradas enviando el payload JSON.
     *
     * POST /api/microservicios/tickets/reservar
     */
    @PostMapping("/reservar")
    @SuppressWarnings("unchecked")
    public ResponseEntity<ApiResponse<ReservaEntradaResponseDto>> reservarEntradas(
            @Valid @RequestBody ReservaEntradaRequestDto request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {

        String normalizedKey = normalizeAndValidateIdempotencyKey(idempotencyKey);
        String payloadFingerprint = "RESERVAR:" + request.idEntrada() + ":" + request.cantidad();

        if (normalizedKey != null) {
            evictExpiredIdempotencyEntries();
            IdempotencyEntry existing = idempotencyCache.get(normalizedKey);
            if (existing != null) {
                if (!existing.payloadFingerprint.equals(payloadFingerprint)) {
                    log.warn("Conflicto de idempotencia detectado para Idempotency-Key='{}'", sanitizeForLog(normalizedKey));
                    throw new IdempotencyConflictException(
                            "Conflicto de idempotencia: la clave Idempotency-Key ya fue utilizada con parámetros u operación diferentes."
                    );
                }
                log.info("Retornando respuesta idempotente cacheada para Idempotency-Key='{}'", sanitizeForLog(normalizedKey));
                return ResponseEntity.ok((ApiResponse<ReservaEntradaResponseDto>) existing.response);
            }
        }

        log.info("Petición REST de reserva recibida: idEntrada={}, cantidad={}",
                request.idEntrada(), request.cantidad());

        ReservaEntradaResponseDto response = ticketingReservationService.reservar(
                request.idEntrada(),
                request.cantidad()
        );

        ApiResponse<ReservaEntradaResponseDto> apiResponse = ApiResponse.success(
                String.format("Reserva confirmada en el sistema SOAP con código '%s'", response.codigoConfirmacion()),
                response
        );

        if (normalizedKey != null) {
            idempotencyCache.put(normalizedKey, new IdempotencyEntry(
                    payloadFingerprint,
                    apiResponse,
                    System.currentTimeMillis()
            ));
        }

        return ResponseEntity.ok(apiResponse);
    }

    /**
     * Endpoint de compensación para liberar entradas previamente reservadas en el sistema SOAP.
     *
     * POST /api/microservicios/tickets/liberar
     */
    @PostMapping("/liberar")
    @SuppressWarnings("unchecked")
    public ResponseEntity<ApiResponse<LiberacionEntradaResponseDto>> liberarEntradas(
            @Valid @RequestBody ReservaEntradaRequestDto request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {

        String normalizedKey = normalizeAndValidateIdempotencyKey(idempotencyKey);
        String payloadFingerprint = "LIBERAR:" + request.idEntrada() + ":" + request.cantidad();

        if (normalizedKey != null) {
            evictExpiredIdempotencyEntries();
            IdempotencyEntry existing = idempotencyCache.get(normalizedKey);
            if (existing != null) {
                if (!existing.payloadFingerprint.equals(payloadFingerprint)) {
                    log.warn("Conflicto de idempotencia detectado para Idempotency-Key='{}'", sanitizeForLog(normalizedKey));
                    throw new IdempotencyConflictException(
                            "Conflicto de idempotencia: la clave Idempotency-Key ya fue utilizada con parámetros u operación diferentes."
                    );
                }
                log.info("Retornando respuesta idempotente cacheada para Idempotency-Key='{}'", sanitizeForLog(normalizedKey));
                return ResponseEntity.ok((ApiResponse<LiberacionEntradaResponseDto>) existing.response);
            }
        }

        log.info("Petición REST de liberación recibida: idEntrada={}, cantidad={}",
                request.idEntrada(), request.cantidad());

        LiberacionEntradaResponseDto response = ticketingReservationService.liberar(
                request.idEntrada(),
                request.cantidad()
        );

        ApiResponse<LiberacionEntradaResponseDto> apiResponse = ApiResponse.success(
                String.format("Liberación confirmada en el sistema SOAP con código '%s'", response.codigoConfirmacion()),
                response
        );

        if (normalizedKey != null) {
            idempotencyCache.put(normalizedKey, new IdempotencyEntry(
                    payloadFingerprint,
                    apiResponse,
                    System.currentTimeMillis()
            ));
        }

        return ResponseEntity.ok(apiResponse);
    }

    private String normalizeAndValidateIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return null;
        }
        String trimmed = idempotencyKey.trim();
        if (!SAFE_IDEMPOTENCY_KEY_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException(
                    "Cabecera Idempotency-Key inválida: debe ser alfanumérica (1 a 128 caracteres)."
            );
        }
        return trimmed;
    }

    private String sanitizeForLog(String value) {
        if (value == null) {
            return "";
        }
        String sanitized = value.replaceAll("[\\r\\n\\t\\f\\u0000-\\u001F\\u007F]+", "_");
        return sanitized.length() > 100 ? sanitized.substring(0, 100) : sanitized;
    }

    private void evictExpiredIdempotencyEntries() {
        long now = System.currentTimeMillis();
        if (idempotencyCache.size() >= MAX_IDEMPOTENCY_CACHE_SIZE) {
            idempotencyCache.entrySet().removeIf(entry -> (now - entry.getValue().createdAtMillis) > IDEMPOTENCY_TTL_MILLIS);
            if (idempotencyCache.size() >= MAX_IDEMPOTENCY_CACHE_SIZE) {
                idempotencyCache.clear();
            }
        } else {
            idempotencyCache.entrySet().removeIf(entry -> (now - entry.getValue().createdAtMillis) > IDEMPOTENCY_TTL_MILLIS);
        }
    }

    private static final class IdempotencyEntry {
        private final String payloadFingerprint;
        private final ApiResponse<?> response;
        private final long createdAtMillis;

        private IdempotencyEntry(
                String payloadFingerprint,
                ApiResponse<?> response,
                long createdAtMillis) {
            this.payloadFingerprint = payloadFingerprint;
            this.response = response;
            this.createdAtMillis = createdAtMillis;
        }
    }
}
