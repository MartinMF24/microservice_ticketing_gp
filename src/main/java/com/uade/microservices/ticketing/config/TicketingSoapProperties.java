package com.uade.microservices.ticketing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Propiedades de configuración para la conexión con el servicio legado SOAP F1 Ticketing.
 */
@Component
@ConfigurationProperties(prefix = "ticketing.soap")
public class TicketingSoapProperties {

    /**
     * URL del WSDL publicado por el servicio SOAP (variable de entorno TICKETING_WSDL_URL).
     */
    private String wsdlUrl = "http://localhost:8080/ws/ticketing.wsdl";

    /**
     * URL del endpoint SOAP directo donde se despachan las solicitudes (POST).
     */
    private String endpointUrl = "http://localhost:8080/ws/ticketing";

    public static final int MAX_TIMEOUT_MS = 5000;
    public static final int MIN_TIMEOUT_MS = 500;

    /**
     * Timeout de conexión en milisegundos (máximo 5000 ms).
     */
    private int connectTimeout = 4000;

    /**
     * Timeout de lectura en milisegundos (máximo 5000 ms).
     */
    private int readTimeout = 5000;

    /**
     * Habilita el mecanismo de fallback con el catálogo interno en caso de indisponibilidad del servicio SOAP.
     */
    private boolean fallbackEnabled = true;

    public String getWsdlUrl() {
        return wsdlUrl;
    }

    public void setWsdlUrl(String wsdlUrl) {
        this.wsdlUrl = wsdlUrl;
    }

    public String getEndpointUrl() {
        return endpointUrl;
    }

    public void setEndpointUrl(String endpointUrl) {
        this.endpointUrl = endpointUrl;
    }

    public int getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(int connectTimeout) {
        if (connectTimeout <= 0) {
            this.connectTimeout = 4000;
        } else {
            this.connectTimeout = Math.min(Math.max(connectTimeout, MIN_TIMEOUT_MS), MAX_TIMEOUT_MS);
        }
    }

    public int getReadTimeout() {
        return readTimeout;
    }

    public void setReadTimeout(int readTimeout) {
        if (readTimeout <= 0) {
            this.readTimeout = MAX_TIMEOUT_MS;
        } else {
            this.readTimeout = Math.min(Math.max(readTimeout, MIN_TIMEOUT_MS), MAX_TIMEOUT_MS);
        }
    }

    public boolean isFallbackEnabled() {
        return fallbackEnabled;
    }

    public void setFallbackEnabled(boolean fallbackEnabled) {
        this.fallbackEnabled = fallbackEnabled;
    }
}
