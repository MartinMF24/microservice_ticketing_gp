package com.uade.microservices.ticketing.shared.exception;

import com.uade.microservices.ticketing.shared.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.xml.ws.WebServiceException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Manejador global de excepciones para el microservicio ETL de Ticketing.
 * Centraliza la captura de errores de validación, conectividad con Supabase,
 * restricciones de integridad de datos, conflictos de idempotencia y fallos de comunicación
 * con el servicio SOAP, emitiendo respuestas compatibles con RFC 9457 (Problem Details)
 * y previniendo fugas de información sensible de infraestructura (CWE-209).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleResourceNotFoundException(
            ResourceNotFoundException ex,
            HttpServletRequest request) {
        log.warn("Recurso no encontrado: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(HttpStatus.NOT_FOUND, ex.getMessage(), resolveInstance(request)));
    }

    @ExceptionHandler(StockInsuficienteException.class)
    public ResponseEntity<ApiResponse<Void>> handleStockInsuficienteException(
            StockInsuficienteException ex,
            HttpServletRequest request) {
        log.warn("Stock insuficiente en reserva SOAP: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(HttpStatus.CONFLICT, ex.getMessage(), resolveInstance(request)));
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ApiResponse<Void>> handleIdempotencyConflictException(
            IdempotencyConflictException ex,
            HttpServletRequest request) {
        log.warn("Conflicto de idempotencia detectado: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(HttpStatus.CONFLICT, ex.getMessage(), resolveInstance(request)));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidationException(
            MethodArgumentNotValidException ex,
            HttpServletRequest request) {
        String errorMsg = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .reduce((a, b) -> a + ", " + b)
                .orElse("Parámetros de entrada inválidos.");
        log.warn("Error de validación en parámetros de la petición: {}", errorMsg);
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Error de validación: " + errorMsg, resolveInstance(request)));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleHttpMessageNotReadableException(
            HttpMessageNotReadableException ex,
            HttpServletRequest request) {
        log.warn("Cuerpo de petición JSON malformado o ilegible: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(
                        HttpStatus.BAD_REQUEST,
                        "El cuerpo de la petición JSON es inválido, está vacío o contiene tipos de datos incorrectos.",
                        resolveInstance(request)
                ));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodArgumentTypeMismatchException(
            MethodArgumentTypeMismatchException ex,
            HttpServletRequest request) {
        log.warn("Tipo de argumento inválido para parámetro '{}': {}", ex.getName(), ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(
                        HttpStatus.BAD_REQUEST,
                        "Parámetro con formato o tipo inválido: " + ex.getName(),
                        resolveInstance(request)
                ));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleHttpRequestMethodNotSupportedException(
            HttpRequestMethodNotSupportedException ex,
            HttpServletRequest request) {
        log.warn("Método HTTP no soportado: {}", ex.getMethod());
        return ResponseEntity
                .status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ApiResponse.error(
                        HttpStatus.METHOD_NOT_ALLOWED,
                        "Método HTTP '" + ex.getMethod() + "' no permitido para este endpoint.",
                        resolveInstance(request)
                ));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleHttpMediaTypeNotSupportedException(
            HttpMediaTypeNotSupportedException ex,
            HttpServletRequest request) {
        log.warn("Content-Type no soportado: {}", ex.getContentType());
        return ResponseEntity
                .status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(ApiResponse.error(
                        HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                        "Tipo de contenido no soportado. Se requiere 'application/json'.",
                        resolveInstance(request)
                ));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgumentException(
            IllegalArgumentException ex,
            HttpServletRequest request) {
        log.warn("Argumento inválido: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(HttpStatus.BAD_REQUEST, ex.getMessage(), resolveInstance(request)));
    }

    @ExceptionHandler(CannotCreateTransactionException.class)
    public ResponseEntity<ApiResponse<Void>> handleCannotCreateTransactionException(
            CannotCreateTransactionException ex,
            HttpServletRequest request) {
        log.error("Fallo de conexión con la base de datos (Supabase): {}", ex.getMessage(), ex);
        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.error(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Servicio de base de datos temporalmente no disponible. Intente nuevamente más tarde.",
                        resolveInstance(request)
                ));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleDataIntegrityViolationException(
            DataIntegrityViolationException ex,
            HttpServletRequest request) {
        log.error("Violación de integridad de datos en la base de datos: {}", ex.getMessage(), ex);
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(
                        HttpStatus.CONFLICT,
                        "Error de integridad de datos: la operación viola una restricción de la base de datos.",
                        resolveInstance(request)
                ));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalStateException(
            IllegalStateException ex,
            HttpServletRequest request) {
        log.warn("Estado inválido en ejecución de proceso ETL: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiResponse.error(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage(), resolveInstance(request)));
    }

    @ExceptionHandler(jakarta.xml.ws.soap.SOAPFaultException.class)
    public ResponseEntity<ApiResponse<Void>> handleSoapFaultException(
            jakarta.xml.ws.soap.SOAPFaultException ex,
            HttpServletRequest request) {
        String faultString = (ex.getFault() != null && ex.getFault().getFaultString() != null)
                ? ex.getFault().getFaultString()
                : ex.getMessage();

        if (faultString != null && (faultString.toLowerCase().contains("stock") || faultString.toLowerCase().contains("insuficiente"))) {
            log.warn("SOAP Fault de falta de stock capturado en handler global: {}", faultString);
            return ResponseEntity
                    .status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error(HttpStatus.CONFLICT, "Stock insuficiente para realizar la reserva", resolveInstance(request)));
        }

        log.error("Error SOAPFaultException: {}", ex.getMessage(), ex);
        return ResponseEntity
                .status(HttpStatus.BAD_GATEWAY)
                .body(ApiResponse.error(
                        HttpStatus.BAD_GATEWAY,
                        "Error reportado por el servicio externo de ticketing.",
                        resolveInstance(request)
                ));
    }

    @ExceptionHandler(WebServiceException.class)
    public ResponseEntity<ApiResponse<Void>> handleWebServiceException(
            WebServiceException ex,
            HttpServletRequest request) {
        String msg = ex.getMessage() != null ? ex.getMessage() : "";
        if (msg.toLowerCase().contains("stock insuficiente") || msg.toLowerCase().contains("sin stock")) {
            log.warn("WebServiceException por stock insuficiente capturada en handler global: {}", msg);
            return ResponseEntity
                    .status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error(HttpStatus.CONFLICT, "Stock insuficiente para realizar la reserva", resolveInstance(request)));
        }

        log.error("Error de comunicación con el servicio legado SOAP F1 Ticketing: {}", ex.getMessage(), ex);
        return ResponseEntity
                .status(HttpStatus.BAD_GATEWAY)
                .body(ApiResponse.error(
                        HttpStatus.BAD_GATEWAY,
                        "Error de comunicación con el servicio externo de ticketing.",
                        resolveInstance(request)
                ));
    }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResourceFoundException(
            org.springframework.web.servlet.resource.NoResourceFoundException ex,
            HttpServletRequest request) {
        log.debug("Recurso o ruta no encontrada: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Recurso no encontrado.", resolveInstance(request)));
    }

    @ExceptionHandler(org.springframework.web.servlet.NoHandlerFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoHandlerFoundException(
            org.springframework.web.servlet.NoHandlerFoundException ex,
            HttpServletRequest request) {
        log.debug("Endpoint no encontrado: {} {}", ex.getHttpMethod(), ex.getRequestURL());
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Recurso o endpoint no encontrado.", resolveInstance(request)));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGenericException(
            Exception ex,
            HttpServletRequest request) {
        log.error("Error no controlado en el microservicio: {}", ex.getMessage(), ex);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "Ha ocurrido un error interno procesando la solicitud.",
                        resolveInstance(request)
                ));
    }

    private String resolveInstance(HttpServletRequest request) {
        if (request == null || request.getRequestURI() == null || request.getRequestURI().isBlank()) {
            return "about:blank";
        }
        return request.getRequestURI();
    }
}
