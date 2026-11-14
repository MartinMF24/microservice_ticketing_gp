package com.uade.microservices.ticketing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Propiedades de configuración de seguridad para el microservicio de Ticketing.
 */
@Component
@ConfigurationProperties(prefix = "ticketing.security")
public class TicketingSecurityProperties {

    private boolean apiKeyEnabled = false;
    private String apiKey = "";

    public boolean isApiKeyEnabled() {
        return apiKeyEnabled;
    }

    public void setApiKeyEnabled(boolean apiKeyEnabled) {
        this.apiKeyEnabled = apiKeyEnabled;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }
}
