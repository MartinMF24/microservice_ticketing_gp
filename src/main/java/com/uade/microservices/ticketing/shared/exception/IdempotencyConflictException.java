package com.uade.microservices.ticketing.shared.exception;

/**
 * Excepción lanzada cuando una clave de idempotencia ({@code Idempotency-Key})
 * es reutilizada con un payload diferente o existe una operación concurrente en conflicto (HTTP 409 Conflict).
 */
public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException(String message) {
        super(message);
    }
}
