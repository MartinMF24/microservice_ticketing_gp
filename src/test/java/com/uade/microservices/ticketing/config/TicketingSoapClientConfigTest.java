package com.uade.microservices.ticketing.config;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.xml.ws.BindingProvider;
import java.io.StringReader;
import java.util.Map;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;
import soap.ticketing.f1.legacy.F1TicketingSoapPort;

/**
 * Pruebas unitarias de seguridad y resiliencia para la configuración del cliente SOAP,
 * endurecimiento contra XXE y políticas CORS.
 */
class TicketingSoapClientConfigTest {

    @Test
    @DisplayName("Timeouts SOAP: Por defecto y ante valores excesivos (> 5000 ms), connectTimeout y readTimeout deben acotarse a <= 5000 ms")
    void soapPort_ShouldEnforceTimeoutsLessThanOrEqualTo5000Ms() {
        TicketingSoapProperties properties = new TicketingSoapProperties();
        assertTrue(properties.getConnectTimeout() <= 5000, "Default connectTimeout debe ser <= 5000 ms");
        assertTrue(properties.getReadTimeout() <= 5000, "Default readTimeout debe ser <= 5000 ms");

        // Intentar configurar valores excesivos (30s y 60s)
        properties.setConnectTimeout(30000);
        properties.setReadTimeout(60000);
        properties.setWsdlUrl("invalid://offline-wsdl");
        properties.setEndpointUrl("http://localhost:8080/ws/ticketing");

        assertEquals(5000, properties.getConnectTimeout());
        assertEquals(5000, properties.getReadTimeout());

        TicketingSoapClientConfig clientConfig = new TicketingSoapClientConfig(properties);
        assertEquals("", System.getProperty("javax.xml.accessExternalDTD"));
        F1TicketingSoapPort port = clientConfig.f1TicketingSoapPort();
        assertNotNull(port);

        BindingProvider bp = (BindingProvider) port;
        Map<String, Object> ctx = bp.getRequestContext();

        int connectTimeout = (int) ctx.get("jakarta.xml.ws.client.connectionTimeout");
        int receiveTimeout = (int) ctx.get("jakarta.xml.ws.client.receiveTimeout");
        int metroConnectTimeout = (int) ctx.get("com.sun.xml.ws.connect.timeout");
        int metroRequestTimeout = (int) ctx.get("com.sun.xml.ws.request.timeout");

        assertTrue(connectTimeout <= 5000 && connectTimeout > 0);
        assertTrue(receiveTimeout <= 5000 && receiveTimeout > 0);
        assertEquals(5000, metroConnectTimeout);
        assertEquals(5000, metroRequestTimeout);
        assertEquals("http://localhost:8080/ws/ticketing", ctx.get(BindingProvider.ENDPOINT_ADDRESS_PROPERTY));
    }

    @Test
    @DisplayName("Prevención XXE (DOM): createSecureDocumentBuilderFactory debe bloquear payloads XML con DOCTYPE / Entidades Externas")
    void createSecureDocumentBuilderFactory_ShouldRejectXxePayload() throws Exception {
        DocumentBuilderFactory dbf = TicketingSoapClientConfig.createSecureDocumentBuilderFactory();
        DocumentBuilder builder = dbf.newDocumentBuilder();

        String maliciousXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE foo [
                    <!ELEMENT foo ANY >
                    <!ENTITY xxe SYSTEM "file:///etc/passwd" >
                ]>
                <foo>&xxe;</foo>
                """;

        assertThrows(SAXParseException.class, () ->
                builder.parse(new InputSource(new StringReader(maliciousXml)))
        );
    }

    @Test
    @DisplayName("Prevención XXE (StAX): createSecureXmlInputFactory debe deshabilitar DTD y entidades externas")
    void createSecureXmlInputFactory_ShouldDisableDtdAndExternalEntities() throws Exception {
        XMLInputFactory xif = TicketingSoapClientConfig.createSecureXmlInputFactory();
        assertEquals(Boolean.FALSE, xif.getProperty(XMLInputFactory.SUPPORT_DTD));
        assertEquals(Boolean.FALSE, xif.getProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES));

        String maliciousXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE foo [
                    <!ENTITY xxe SYSTEM "http://169.254.169.254/latest/meta-data/" >
                ]>
                <foo>&xxe;</foo>
                """;

        XMLStreamReader reader = xif.createXMLStreamReader(new StringReader(maliciousXml));
        assertThrows(XMLStreamException.class, () -> {
            while (reader.hasNext()) {
                reader.next();
            }
        });
    }

    @Test
    @DisplayName("CORS: sanitizeOrigins debe prohibir el comodín '*' y usar orígenes explícitos seguros")
    void corsConfig_ShouldRejectWildcardOrigin() {
        CorsConfig corsConfig = new CorsConfig();
        String[] resultFromWildcard = corsConfig.sanitizeOrigins(new String[]{"*"});
        assertFalse(java.util.Arrays.asList(resultFromWildcard).contains("*"));
        assertTrue(resultFromWildcard.length >= 1);

        String[] explicitOrigins = corsConfig.sanitizeOrigins(new String[]{"https://app.f1tickets.com", "*"});
        assertArrayEquals(new String[]{"https://app.f1tickets.com"}, explicitOrigins);
    }
}
