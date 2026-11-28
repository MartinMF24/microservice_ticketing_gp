package com.uade.microservices.ticketing.shared.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.uade.microservices.ticketing.shared.response.ApiResponse;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.soap.SOAPFault;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("GlobalExceptionHandler: cubre DB, estado, SOAPFault, WebServiceException, 404 y 500")
    void coversAllExceptionHandlers() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/microservicios/tickets/reservar");

        ResponseEntity<ApiResponse<Void>> dbDown = handler.handleCannotCreateTransactionException(
                new CannotCreateTransactionException("DB down"), req);
        assertThat(dbDown.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);

        ResponseEntity<ApiResponse<Void>> integrity = handler.handleDataIntegrityViolationException(
                new DataIntegrityViolationException("constraint"), req);
        assertThat(integrity.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<ApiResponse<Void>> illegalState = handler.handleIllegalStateException(
                new IllegalStateException("No event"), req);
        assertThat(illegalState.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);

        SOAPFault stockFault = SOAPFactory.newInstance().createFault();
        stockFault.setFaultString("Stock insuficiente");
        ResponseEntity<ApiResponse<Void>> soapStock = handler.handleSoapFaultException(
                new SOAPFaultException(stockFault), req);
        assertThat(soapStock.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        SOAPFault genericFault = SOAPFactory.newInstance().createFault();
        genericFault.setFaultString("Backend error");
        ResponseEntity<ApiResponse<Void>> soapGeneric = handler.handleSoapFaultException(
                new SOAPFaultException(genericFault), req);
        assertThat(soapGeneric.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);

        ResponseEntity<ApiResponse<Void>> wsStock = handler.handleWebServiceException(
                new WebServiceException("Sin stock en grada"), req);
        assertThat(wsStock.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<ApiResponse<Void>> wsGeneric = handler.handleWebServiceException(
                new WebServiceException("Connection refused"), req);
        assertThat(wsGeneric.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);

        ResponseEntity<ApiResponse<Void>> noResource = handler.handleNoResourceFoundException(
                new NoResourceFoundException(HttpMethod.GET, "/missing", "/missing"), req);
        assertThat(noResource.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<ApiResponse<Void>> noHandler = handler.handleNoHandlerFoundException(
                new NoHandlerFoundException("GET", "/missing", HttpHeaders.EMPTY), req);
        assertThat(noHandler.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<ApiResponse<Void>> generic = handler.handleGenericException(
                new RuntimeException("boom"), null);
        assertThat(generic.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(generic.getBody().getInstance()).isEqualTo("about:blank");

        ResourceNotFoundException rnfe = new ResourceNotFoundException("Not found");
        assertThat(rnfe.getMessage()).isEqualTo("Not found");
    }
}
