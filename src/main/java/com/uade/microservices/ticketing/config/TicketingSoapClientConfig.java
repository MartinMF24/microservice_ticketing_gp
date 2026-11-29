package com.uade.microservices.ticketing.config;

import jakarta.xml.ws.BindingProvider;
import java.net.URI;
import java.net.URL;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLInputFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import soap.ticketing.f1.legacy.F1TicketingSoapPort;
import soap.ticketing.f1.legacy.F1TicketingSoapPortService;

/**
 * Configuración del cliente JAX-WS para invocar el servicio SOAP de F1 Ticketing.
 * Crea e inyecta el proxy {@link F1TicketingSoapPort} configurado con endurecimiento XML contra XXE,
 * URL de destino y timeouts acotados (máximo 5 segundos).
 */
@Configuration
public class TicketingSoapClientConfig {

    private static final Logger log = LoggerFactory.getLogger(TicketingSoapClientConfig.class);

    public static final int MAX_SOAP_TIMEOUT_MS = 5000;
    public static final int MIN_SOAP_TIMEOUT_MS = 500;

    private final TicketingSoapProperties properties;

    public TicketingSoapClientConfig(TicketingSoapProperties properties) {
        this.properties = properties;
        applyXmlSecurityHardening();
    }

    /**
     * Aplica directivas globales JAXP para prevenir ataques XML External Entity (XXE)
     * y Server-Side Request Forgery (SSRF) vía DTDs o esquemas externos remotos.
     */
    public static void applyXmlSecurityHardening() {
        System.setProperty("javax.xml.accessExternalDTD", "");
        System.setProperty("javax.xml.accessExternalSchema", "");
    }

    /**
     * Crea una instancia de {@link DocumentBuilderFactory} endurecida contra XXE según OWASP ASVS.
     */
    public static DocumentBuilderFactory createSecureDocumentBuilderFactory() throws ParserConfigurationException {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
        dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        dbf.setXIncludeAware(false);
        dbf.setExpandEntityReferences(false);
        dbf.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        dbf.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        return dbf;
    }

    /**
     * Crea una instancia de {@link XMLInputFactory} (StAX) endurecida contra XXE y DTDs externos.
     */
    public static XMLInputFactory createSecureXmlInputFactory() {
        XMLInputFactory xif = XMLInputFactory.newInstance();
        xif.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        xif.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        try {
            xif.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        } catch (IllegalArgumentException ignored) {
            // Algunas implementaciones StAX solo usan SUPPORT_DTD e IS_SUPPORTING_EXTERNAL_ENTITIES
        }
        return xif;
    }

    @Bean
    public F1TicketingSoapPort f1TicketingSoapPort() {
        applyXmlSecurityHardening();

        F1TicketingSoapPortService service;
        String configuredWsdl = properties.getWsdlUrl();

        try {
            log.info("Inicializando cliente JAX-WS con WSDL: {}", configuredWsdl);
            URL wsdlUrl = URI.create(configuredWsdl).toURL();
            service = new F1TicketingSoapPortService(wsdlUrl);
        } catch (Throwable ex) {
            log.warn("No se pudo inicializar con el WSDL remoto '{}' durante el arranque ({}). Usando WSDL local empaquetado.",
                    configuredWsdl, ex.getMessage());
            URL localWsdl = getClass().getClassLoader().getResource("wsdl/ticketing.wsdl");
            if (localWsdl != null) {
                try {
                    service = new F1TicketingSoapPortService(localWsdl);
                } catch (Throwable t) {
                    service = new F1TicketingSoapPortService();
                }
            } else {
                service = new F1TicketingSoapPortService();
            }
        }

        F1TicketingSoapPort port = service.getF1TicketingSoapPortSoap11();
        BindingProvider bp = (BindingProvider) port;

        // Configurar dirección del endpoint de destino
        String endpoint = properties.getEndpointUrl();
        if (endpoint != null && !endpoint.isBlank()) {
            bp.getRequestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, endpoint);
            log.info("Endpoint SOAP configurado en: {}", endpoint);
        }

        // Acotar timeouts efectivos <= 5000 ms (5 segundos)
        int effectiveConnectTimeout = clampTimeout(properties.getConnectTimeout(), 4000);
        int effectiveReadTimeout = clampTimeout(properties.getReadTimeout(), MAX_SOAP_TIMEOUT_MS);

        // Validar e inicializar factorías seguras anti-XXE y propagar propiedades al RequestContext
        try {
            createSecureDocumentBuilderFactory();
            createSecureXmlInputFactory();
        } catch (ParserConfigurationException ex) {
            throw new IllegalStateException("No se pudo inicializar el endurecimiento XML anti-XXE", ex);
        }
        bp.getRequestContext().put(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        bp.getRequestContext().put(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

        // Timeouts estándar Jakarta XML-WS y runtime Metro (com.sun.xml.ws)
        bp.getRequestContext().put("jakarta.xml.ws.client.connectionTimeout", effectiveConnectTimeout);
        bp.getRequestContext().put("jakarta.xml.ws.client.receiveTimeout", effectiveReadTimeout);
        bp.getRequestContext().put("com.sun.xml.ws.connect.timeout", effectiveConnectTimeout);
        bp.getRequestContext().put("com.sun.xml.ws.request.timeout", effectiveReadTimeout);

        return port;
    }

    static int clampTimeout(int configuredTimeout, int defaultTimeout) {
        if (configuredTimeout <= 0) {
            return defaultTimeout;
        }
        return Math.min(Math.max(configuredTimeout, MIN_SOAP_TIMEOUT_MS), MAX_SOAP_TIMEOUT_MS);
    }
}
