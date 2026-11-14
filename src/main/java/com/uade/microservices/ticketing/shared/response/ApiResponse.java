package com.uade.microservices.ticketing.shared.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import org.springframework.http.HttpStatus;

/**
 * Contenedor genérico para respuestas uniformes de la API REST.
 * Soporta retrocompatibilidad total ({@code success}, {@code message}, {@code data})
 * e incorpora los campos estándar de Problem Details (RFC 9457) para respuestas de error.
 *
 * @param <T> Tipo de dato encapsulado en la respuesta.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiResponse<T> {

    private boolean success;
    private String message;

    @JsonInclude(JsonInclude.Include.ALWAYS)
    private T data;

    // Campos RFC 9457 (Problem Details for HTTP APIs) y metadatos de trazabilidad en errores
    private String type;
    private String title;
    private Integer status;
    private String detail;
    private String instance;
    private String timestamp;
    private String error;
    private String path;

    public ApiResponse() {
    }

    public ApiResponse(boolean success, String message, T data) {
        this.success = success;
        this.message = message;
        this.data = data;
    }

    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(true, "Operación exitosa", data);
    }

    public static <T> ApiResponse<T> success(String message, T data) {
        return new ApiResponse<>(true, message, data);
    }

    public static <T> ApiResponse<T> error(String message) {
        return error(HttpStatus.BAD_REQUEST, message, "about:blank");
    }

    public static <T> ApiResponse<T> error(HttpStatus httpStatus, String message, String instance) {
        HttpStatus resolvedStatus = httpStatus != null ? httpStatus : HttpStatus.INTERNAL_SERVER_ERROR;
        String resolvedInstance = (instance != null && !instance.isBlank()) ? instance : "about:blank";
        String resolvedMessage = (message != null && !message.isBlank()) ? message : resolvedStatus.getReasonPhrase();

        ApiResponse<T> response = new ApiResponse<>(false, resolvedMessage, null);
        response.setType("urn:problem-type:" + resolvedStatus.value());
        response.setTitle(resolvedStatus.getReasonPhrase());
        response.setStatus(resolvedStatus.value());
        response.setDetail(resolvedMessage);
        response.setInstance(resolvedInstance);
        response.setTimestamp(OffsetDateTime.now().toString());
        response.setError(resolvedStatus.getReasonPhrase());
        response.setPath(resolvedInstance);
        return response;
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public String getDetail() {
        return detail;
    }

    public void setDetail(String detail) {
        this.detail = detail;
    }

    public String getInstance() {
        return instance;
    }

    public void setInstance(String instance) {
        this.instance = instance;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }
}
