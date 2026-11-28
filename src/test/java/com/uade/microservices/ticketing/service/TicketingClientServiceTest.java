package com.uade.microservices.ticketing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.uade.microservices.ticketing.config.TicketingSoapProperties;
import com.uade.microservices.ticketing.model.GranPremioTarget;
import com.uade.microservices.ticketing.shared.exception.StockInsuficienteException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import jakarta.xml.soap.SOAPFactory;
import jakarta.xml.soap.SOAPFault;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.soap.SOAPFaultException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import soap.ticketing.f1.legacy.ConsultarDisponibilidadRequest;
import soap.ticketing.f1.legacy.ConsultarDisponibilidadResponse;
import soap.ticketing.f1.legacy.F1TicketingSoapPort;
import soap.ticketing.f1.legacy.InventarioGrada;
import soap.ticketing.f1.legacy.LiberarEntradasRequest;
import soap.ticketing.f1.legacy.LiberarEntradasResponse;
import soap.ticketing.f1.legacy.ReservarEntradasRequest;
import soap.ticketing.f1.legacy.ReservarEntradasResponse;
import soap.ticketing.f1.legacy.SinStockFault;
import soap.ticketing.f1.legacy.SinStockFault_Exception;

@ExtendWith(MockitoExtension.class)
class TicketingClientServiceTest {

    @Mock
    private F1TicketingSoapPort soapPort;

    private TicketingSoapProperties properties;
    private CircuitBreaker circuitBreaker;
    private Retry retry;
    private TicketingClientService clientService;

    @BeforeEach
    void setUp() {
        properties = new TicketingSoapProperties();
        properties.setFallbackEnabled(true);

        CircuitBreakerConfig cbConfig = CircuitBreakerConfig.custom()
                .slidingWindowSize(4)
                .minimumNumberOfCalls(4)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .ignoreExceptions(StockInsuficienteException.class, IllegalArgumentException.class)
                .build();
        circuitBreaker = CircuitBreaker.of("ticketingSoapTest", cbConfig);

        RetryConfig retryConfig = RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(1))
                .ignoreExceptions(
                        StockInsuficienteException.class,
                        IllegalArgumentException.class,
                        CallNotPermittedException.class)
                .build();
        retry = Retry.of("ticketingSoapTest", retryConfig);

        clientService = new TicketingClientService(soapPort, properties, circuitBreaker, retry);
    }

    @Test
    @DisplayName("reservarEntradas - Debe retornar el código de confirmación cuando SOAP responde exitosamente")
    void reservarEntradas_Exitoso() throws Exception {
        ReservarEntradasResponse response = new ReservarEntradasResponse();
        response.setCodigoConfirmacion("TKT-99887");

        when(soapPort.reservarEntradas(any(ReservarEntradasRequest.class))).thenReturn(response);

        String confirmation = clientService.reservarEntradas("F1-2026-MAD", "Paddock Club Madrid", 2);

        assertThat(confirmation).isEqualTo("TKT-99887");
        verify(soapPort, times(1)).reservarEntradas(any(ReservarEntradasRequest.class));
    }

    @Test
    @DisplayName("reservarEntradas - SinStockFault_Exception NO dispara retry ni abre el Circuit Breaker")
    void reservarEntradas_SinStockFault_NoDisparaRetryNiAbreCircuito() throws Exception {
        SinStockFault fault = new SinStockFault();
        fault.setMensaje("No hay suficiente stock para la tribuna Pelouse");
        fault.setCodigoError("ERR-STOCK-INSUFICIENTE");

        SinStockFault_Exception soapFault = new SinStockFault_Exception("Fallo SOAP", fault);
        when(soapPort.reservarEntradas(any(ReservarEntradasRequest.class))).thenThrow(soapFault);

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 10))
                    .isInstanceOf(StockInsuficienteException.class)
                    .hasMessageContaining("No hay suficiente stock para la tribuna Pelouse");
        }

        verify(soapPort, times(5)).reservarEntradas(any(ReservarEntradasRequest.class));
        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    @DisplayName("reservarEntradas - Debe mapear WebServiceException con SOAP Fault a StockInsuficienteException")
    void reservarEntradas_WebServiceException_StockInsuficiente() throws Exception {
        String serverFaultMsg = "Client received SOAP Fault from server: Stock insuficiente para realizar la reserva Please see the server log to find more detail regarding exact cause of the failure.";
        when(soapPort.reservarEntradas(any(ReservarEntradasRequest.class)))
                .thenThrow(new WebServiceException(serverFaultMsg));

        assertThatThrownBy(() -> clientService.reservarEntradas("F1-2027-POR", "Bancada Portimão", 99999))
                .isInstanceOf(StockInsuficienteException.class)
                .hasMessage("Stock insuficiente para realizar la reserva");
    }

    @Test
    @DisplayName("reservarEntradas - Debe generar código fallback si ocurre error de conexión y fallback está activo")
    void reservarEntradas_Fallback() throws Exception {
        when(soapPort.reservarEntradas(any(ReservarEntradasRequest.class)))
                .thenThrow(new WebServiceException(new SocketTimeoutException("Read timed out")));

        String confirmation = clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 2);

        assertThat(confirmation).isNotNull();
        assertThat(confirmation).startsWith("TKT-FBK-");
        verify(soapPort, times(2)).reservarEntradas(any(ReservarEntradasRequest.class));
    }

    @Test
    @DisplayName("Resiliencia: Timeout en 1er intento se recupera en el 2do intento (retry acotado a 2)")
    void reservarEntradas_TimeoutYRecuperacionEnSegundoIntento() throws Exception {
        ReservarEntradasResponse response = new ReservarEntradasResponse();
        response.setCodigoConfirmacion("TKT-RETRY-OK");

        when(soapPort.reservarEntradas(any(ReservarEntradasRequest.class)))
                .thenThrow(new WebServiceException("Timeout", new SocketTimeoutException("Read timed out")))
                .thenReturn(response);

        String confirmation = clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 2);

        assertThat(confirmation).isEqualTo("TKT-RETRY-OK");
        verify(soapPort, times(2)).reservarEntradas(any(ReservarEntradasRequest.class));
    }

    @Test
    @DisplayName("Resiliencia: Fallos consecutivos abren el CircuitBreaker y la siguiente llamada corta circuito a fallback")
    void circuitBreaker_AbreYCortaCircuitoConFallback() throws Exception {
        when(soapPort.reservarEntradas(any(ReservarEntradasRequest.class)))
                .thenThrow(new WebServiceException("Connection refused"));

        // 2 llamadas x 2 intentos cada una = 4 fallos registrados -> slidingWindowSize=4 -> OPEN
        clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 1);
        clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 1);

        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        verify(soapPort, times(4)).reservarEntradas(any(ReservarEntradasRequest.class));

        // 3ra llamada: el circuito está OPEN, no debe invocar a soapPort y debe devolver fallback
        String fallback = clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 1);
        assertThat(fallback).startsWith("TKT-FBK-");
        verify(soapPort, times(4)).reservarEntradas(any(ReservarEntradasRequest.class));
    }

    @Test
    @DisplayName("Resiliencia: Con circuito OPEN y fallback deshabilitado lanza WebServiceException sin invocar soapPort")
    void circuitBreaker_AbreYLanzaWebServiceExceptionSinFallback() throws Exception {
        properties.setFallbackEnabled(false);
        when(soapPort.reservarEntradas(any(ReservarEntradasRequest.class)))
                .thenThrow(new WebServiceException("SOAP down"));

        assertThatThrownBy(() -> clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 1))
                .isInstanceOf(WebServiceException.class);
        assertThatThrownBy(() -> clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 1))
                .isInstanceOf(WebServiceException.class);

        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        verify(soapPort, times(4)).reservarEntradas(any(ReservarEntradasRequest.class));

        // 3ra llamada con circuito abierto: no vuelve a llamar a soapPort
        assertThatThrownBy(() -> clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 1))
                .isInstanceOf(WebServiceException.class);
        verify(soapPort, times(4)).reservarEntradas(any(ReservarEntradasRequest.class));
    }

    @Test
    @DisplayName("reservarEntradas - Debe validar que los parámetros no sean nulos o inválidos")
    void reservarEntradas_ValidacionParametros() {
        assertThatThrownBy(() -> clientService.reservarEntradas(null, "Tribuna", 1))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> clientService.reservarEntradas("F1-2026-MAD", "", 1))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> clientService.reservarEntradas("F1-2026-MAD", "Tribuna", 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("liberarEntradas - Debe retornar código de confirmación cuando SOAP responde exitosamente")
    void liberarEntradas_Exitoso() throws Exception {
        LiberarEntradasResponse response = new LiberarEntradasResponse();
        response.setCodigoConfirmacion("REL-54321");
        response.setStockActualizado(502);

        when(soapPort.liberarEntradas(any(LiberarEntradasRequest.class))).thenReturn(response);

        String confirmation = clientService.liberarEntradas("F1-2026-MAD", "Paddock Club Madrid", 2);

        assertThat(confirmation).isEqualTo("REL-54321");
        verify(soapPort, times(1)).liberarEntradas(any(LiberarEntradasRequest.class));
    }

    @Test
    @DisplayName("liberarEntradas - Debe retornar fallback REL-FBK-xxxxx cuando falla SOAP y fallback está habilitado")
    void liberarEntradas_Fallback() throws Exception {
        when(soapPort.liberarEntradas(any(LiberarEntradasRequest.class)))
                .thenThrow(new WebServiceException("Connection timed out"));

        String confirmation = clientService.liberarEntradas("F1-2026-MAD", "Paddock Club Madrid", 2);

        assertThat(confirmation).startsWith("REL-FBK-");
        verify(soapPort, times(2)).liberarEntradas(any(LiberarEntradasRequest.class));
    }

    @Test
    @DisplayName("liberarEntradas - Debe lanzar WebServiceException si falla SOAP y fallback está deshabilitado")
    void liberarEntradas_SinFallback_LanzaWebServiceException() throws Exception {
        properties.setFallbackEnabled(false);
        when(soapPort.liberarEntradas(any(LiberarEntradasRequest.class)))
                .thenThrow(new WebServiceException("SOAP down"));

        assertThatThrownBy(() -> clientService.liberarEntradas("F1-2026-MAD", "Paddock Club Madrid", 2))
                .isInstanceOf(WebServiceException.class);
    }

    @Test
    @DisplayName("liberarEntradas - SinStockFault_Exception se mapea a StockInsuficienteException sin retry")
    void liberarEntradas_SinStockFault() throws Exception {
        SinStockFault fault = new SinStockFault();
        fault.setMensaje("No se encontró la tribuna");
        fault.setCodigoError("ERR-TRIBUNA-NO-ENCONTRADA");

        when(soapPort.liberarEntradas(any(LiberarEntradasRequest.class)))
                .thenThrow(new SinStockFault_Exception("Fault", fault));

        assertThatThrownBy(() -> clientService.liberarEntradas("F1-2026-MAD", "Inexistente", 2))
                .isInstanceOf(StockInsuficienteException.class)
                .hasMessageContaining("No se encontró la tribuna");

        verify(soapPort, times(1)).liberarEntradas(any(LiberarEntradasRequest.class));
    }

    @Test
    @DisplayName("liberarEntradas - Valida parámetros inválidos")
    void liberarEntradas_ValidacionParametros() {
        assertThatThrownBy(() -> clientService.liberarEntradas(" ", "Tribuna", 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> clientService.liberarEntradas("F1-2026-MAD", null, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> clientService.liberarEntradas("F1-2026-MAD", "Tribuna", -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("extractEntradas - Debe retornar gradas cuando el servicio SOAP responde")
    void extractEntradas_Exitoso() {
        ConsultarDisponibilidadResponse response = new ConsultarDisponibilidadResponse();
        InventarioGrada grada = new InventarioGrada();
        grada.setTribuna("Paddock Club Madrid");
        response.getGradas().add(grada);

        when(soapPort.consultarDisponibilidad(any(ConsultarDisponibilidadRequest.class))).thenReturn(response);

        List<InventarioGrada> result = clientService.extractEntradas("F1-2026-MAD");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getTribuna()).isEqualTo("Paddock Club Madrid");
    }

    @Test
    @DisplayName("extractEntradas - Debe retornar lista vacía cuando SOAP responde sin gradas")
    void extractEntradas_RespuestaVacia() {
        when(soapPort.consultarDisponibilidad(any(ConsultarDisponibilidadRequest.class)))
                .thenReturn(new ConsultarDisponibilidadResponse());

        List<InventarioGrada> result = clientService.extractEntradas("F1-2026-MAD");

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("extractEntradas - Debe validar codigoEvento nulo/vacío y lanzar WebServiceException si fallback=false")
    void extractEntradas_ParamInvalidoYSinFallback() {
        assertThatThrownBy(() -> clientService.extractEntradas(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> clientService.extractEntradas("   "))
                .isInstanceOf(IllegalArgumentException.class);

        properties.setFallbackEnabled(false);
        when(soapPort.consultarDisponibilidad(any(ConsultarDisponibilidadRequest.class)))
                .thenThrow(new WebServiceException("Timeout"));

        assertThatThrownBy(() -> clientService.extractEntradas("F1-2026-MAD"))
                .isInstanceOf(WebServiceException.class);
    }

    @ParameterizedTest
    @EnumSource(GranPremioTarget.class)
    @DisplayName("generateFallbackGradas (parametrizado) - Debe generar 4 gradas válidas para cada GranPremioTarget")
    void generateFallbackGradas_TodosLosGrandesPremios(GranPremioTarget target) {
        when(soapPort.consultarDisponibilidad(any(ConsultarDisponibilidadRequest.class)))
                .thenThrow(new WebServiceException("SOAP offline"));

        List<InventarioGrada> gradas = clientService.extractEntradas(target.getCodigoEvento());

        assertThat(gradas).hasSize(4);
        assertThat(gradas).allSatisfy(g -> {
            assertThat(g.getCodigoEvento()).isEqualTo(target.getCodigoEvento());
            assertThat(g.getTribuna()).isNotBlank();
            assertThat(g.getPrecioUsd()).isPositive();
            assertThat(g.getStock()).isPositive();
        });
    }

    @Test
    @DisplayName("generateFallbackGradas - Evento desconocido usa rama default")
    void generateFallbackGradas_EventoDesconocido() {
        List<InventarioGrada> gradas = clientService.generateFallbackGradas("F1-2099-UNK");

        assertThat(gradas).hasSize(4);
        assertThat(gradas.get(0).getCarrera()).isEqualTo("Gran Premio");
    }

    @Test
    @DisplayName("Constructor por defecto inicializa CircuitBreaker y Retry correctamente")
    void constructorPorDefectoInicializaResiliencia() {
        TicketingClientService defaultClient = new TicketingClientService(soapPort, properties);
        assertThat(defaultClient.getSoapCircuitBreaker()).isNotNull();
        assertThat(defaultClient.getSoapCircuitBreaker().getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    @DisplayName("SOAPFaultException de negocio y técnico en reservarEntradas y liberarEntradas")
    void soapFaultExceptions_MapeoCorrecto() throws Exception {
        SOAPFault stockFault = SOAPFactory.newInstance().createFault();
        stockFault.setFaultString("ERR-STOCK-INSUFICIENTE: Sin stock disponible...");
        when(soapPort.reservarEntradas(any(ReservarEntradasRequest.class)))
                .thenThrow(new SOAPFaultException(stockFault));

        assertThatThrownBy(() -> clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 2))
                .isInstanceOf(StockInsuficienteException.class)
                .hasMessageContaining("ERR-STOCK-INSUFICIENTE");

        SOAPFault genericFault = SOAPFactory.newInstance().createFault();
        genericFault.setFaultString("Internal server failure");
        properties.setFallbackEnabled(false);
        when(soapPort.liberarEntradas(any(LiberarEntradasRequest.class)))
                .thenThrow(new SOAPFaultException(genericFault));

        assertThatThrownBy(() -> clientService.liberarEntradas("F1-2026-MAD", "Pelouse", 2))
                .isInstanceOf(WebServiceException.class);
    }

    @Test
    @DisplayName("Respuesta vacía de SOAP en reservarEntradas y liberarEntradas dispara fallback o WebServiceException")
    void respuestaVaciaSoap_ManejoCorrecto() throws Exception {
        properties.setFallbackEnabled(false);
        when(soapPort.reservarEntradas(any(ReservarEntradasRequest.class)))
                .thenReturn(new ReservarEntradasResponse());
        when(soapPort.liberarEntradas(any(LiberarEntradasRequest.class)))
                .thenReturn(new LiberarEntradasResponse());

        assertThatThrownBy(() -> clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 1))
                .isInstanceOf(WebServiceException.class);
        assertThatThrownBy(() -> clientService.liberarEntradas("F1-2026-MAD", "Pelouse", 1))
                .isInstanceOf(WebServiceException.class);
    }

    @Test
    @DisplayName("Excepciones anidadas con SinStockFault_Exception, SOAPFaultException y mensajes sin stock")
    void excepcionesAnidadasSinStock() throws Exception {
        SinStockFault faultSinInfo = new SinStockFault();
        SinStockFault_Exception nestedSinStock = new SinStockFault_Exception("Sin stock en grada", faultSinInfo);
        when(soapPort.reservarEntradas(any(ReservarEntradasRequest.class)))
                .thenThrow(new RuntimeException("Wrapper", nestedSinStock));

        assertThatThrownBy(() -> clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 1))
                .isInstanceOf(StockInsuficienteException.class)
                .hasMessageContaining("Sin stock en grada");

        SOAPFault soapFault = SOAPFactory.newInstance().createFault();
        soapFault.setFaultString("stock no disponible para tribuna");
        when(soapPort.liberarEntradas(any(LiberarEntradasRequest.class)))
                .thenThrow(new RuntimeException("Wrapper", new SOAPFaultException(soapFault)));

        assertThatThrownBy(() -> clientService.liberarEntradas("F1-2026-MAD", "Pelouse", 1))
                .isInstanceOf(StockInsuficienteException.class)
                .hasMessageContaining("stock no disponible");

        when(soapPort.reservarEntradas(any(ReservarEntradasRequest.class)))
                .thenThrow(new SinStockFault_Exception("   ", (SinStockFault) null));
        assertThatThrownBy(() -> clientService.reservarEntradas("F1-2026-MAD", "Pelouse", 1))
                .isInstanceOf(StockInsuficienteException.class)
                .hasMessage("Stock insuficiente para realizar la reserva");
    }
}
