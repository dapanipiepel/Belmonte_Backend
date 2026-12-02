package com.belmonte.viajes_service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.belmonte.viajes_service.dto.ConfirmarPagoWebpayRequest;
import com.belmonte.viajes_service.dto.EvaluacionRequest;
import com.belmonte.viajes_service.dto.IniciarPagoWebpayRequest;
import com.belmonte.viajes_service.model.EstadoPago;
import com.belmonte.viajes_service.model.Evaluacion;
import com.belmonte.viajes_service.model.MetodoPago;
import com.belmonte.viajes_service.model.Pago;
import com.belmonte.viajes_service.model.Traslado;
import com.belmonte.viajes_service.model.Ubicacion;
import com.belmonte.viajes_service.repository.EstadoPagoRepository;
import com.belmonte.viajes_service.repository.EvaluacionRepository;
import com.belmonte.viajes_service.repository.MetodoPagoRepository;
import com.belmonte.viajes_service.repository.PagoRepository;
import com.belmonte.viajes_service.repository.TrasladoRepository;
import com.belmonte.viajes_service.service.EvaluacionService;
import com.belmonte.viajes_service.service.PagoService;
import com.belmonte.viajes_service.service.TrasladoService;
import com.belmonte.viajes_service.service.ValidacionRecursosClient;
import com.belmonte.viajes_service.service.WebpayClient;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

class PagoYEvaluacionServiceTest {

    @Test
    void webpayClientRechazaUrlDeProduccion() {
        assertThrows(IllegalStateException.class, () -> new WebpayClient(
                "https://webpay3g.transbank.cl",
                "597055555532",
                "api-key",
                "PRODUCCION",
                new ObjectMapper()));
    }

    @Test
    void pagoServiceValidaRolAdministradorTrasladoExistenteYElegibilidad() {
        TrasladoRepository trasladoRepo = mock(TrasladoRepository.class);
        TrasladoService trasladoService = mock(TrasladoService.class);
        PagoRepository pagoRepo = mock(PagoRepository.class);
        MetodoPagoRepository metodoRepo = mock(MetodoPagoRepository.class);
        EstadoPagoRepository estadoRepo = mock(EstadoPagoRepository.class);
        ValidacionRecursosClient recursosClient = mock(ValidacionRecursosClient.class);
        WebpayClient webpayClient = mock(WebpayClient.class);

        PagoService service = new PagoService(
                trasladoRepo, trasladoService, pagoRepo, metodoRepo, estadoRepo,
                recursosClient, webpayClient, "http://localhost:8080/api/pagos/webpay/retorno");

        var inicioReq = new IniciarPagoWebpayRequest(10L, new BigDecimal("25000"), null);

        ResponseStatusException noAdmin = assertThrows(ResponseStatusException.class,
                () -> service.iniciarPagoWebpay(inicioReq, 1L, false));
        assertEquals(403, noAdmin.getStatusCode().value());

        when(trasladoRepo.findById(10L)).thenReturn(Optional.empty());
        ResponseStatusException noExiste = assertThrows(ResponseStatusException.class,
                () -> service.iniciarPagoWebpay(inicioReq, 1L, true));
        assertEquals(404, noExiste.getStatusCode().value());

        Traslado traslado = crearTraslado(10L, 7L, 20L);
        when(trasladoRepo.findById(10L)).thenReturn(Optional.of(traslado));
        when(trasladoService.estadoActual(traslado)).thenReturn("CANCELADO");
        ResponseStatusException cancelado = assertThrows(ResponseStatusException.class,
                () -> service.iniciarPagoWebpay(inicioReq, 1L, true));
        assertEquals(409, cancelado.getStatusCode().value());

        when(trasladoService.estadoActual(traslado)).thenReturn("FINALIZADO");
        when(pagoRepo.existsByTraslado_IdAndEstadoPago_Codigo(10L, "APROBADO")).thenReturn(true);
        ResponseStatusException duplicado = assertThrows(ResponseStatusException.class,
                () -> service.iniciarPagoWebpay(inicioReq, 1L, true));
        assertEquals(409, duplicado.getStatusCode().value());
    }

    @Test
    void pagoServiceApruebaConBoletaUnicaYRechazaSinBoleta() throws Exception {
        TrasladoRepository trasladoRepo = mock(TrasladoRepository.class);
        TrasladoService trasladoService = mock(TrasladoService.class);
        PagoRepository pagoRepo = mock(PagoRepository.class);
        MetodoPagoRepository metodoRepo = mock(MetodoPagoRepository.class);
        EstadoPagoRepository estadoRepo = mock(EstadoPagoRepository.class);
        ValidacionRecursosClient recursosClient = mock(ValidacionRecursosClient.class);
        WebpayClient webpayClient = mock(WebpayClient.class);

        PagoService service = new PagoService(
                trasladoRepo, trasladoService, pagoRepo, metodoRepo, estadoRepo,
                recursosClient, webpayClient, "http://localhost:8080/api/pagos/webpay/retorno");

        Traslado traslado = crearTraslado(15L, 7L, 20L);
        traslado.actualizarTarifa(new BigDecimal("10.00"), 60, "ESTANDAR", 24800L);
        when(trasladoRepo.findByIdForUpdate(15L)).thenReturn(Optional.of(traslado));
        when(trasladoService.estadoActual(traslado)).thenReturn("FINALIZADO");
        when(pagoRepo.existsByTraslado_IdAndEstadoPago_Codigo(15L, "APROBADO")).thenReturn(false);
        when(metodoRepo.findByCodigo("WEBPAY")).thenReturn(Optional.of(new MetodoPago("WEBPAY", "Webpay")));
        when(estadoRepo.findByCodigo("APROBADO")).thenReturn(Optional.of(new EstadoPago("APROBADO", "Aprobado")));
        when(estadoRepo.findByCodigo("RECHAZADO")).thenReturn(Optional.of(new EstadoPago("RECHAZADO", "Rechazado")));
        when(pagoRepo.saveAndFlush(any(Pago.class))).thenAnswer(invocation -> {
            Pago pago = invocation.getArgument(0);
            if (pago.getId() == null) {
                setField(pago, "id", 501L);
            }
            return pago;
        });

        when(webpayClient.confirmarTransaccion("tok-ok")).thenReturn(new WebpayClient.WebpayConfirmacionResult(
                true, new BigDecimal("24800.00"), "BEL-15-AABBCCDD", "AUTHORIZED", 0));

        var aprobado = service.confirmarPagoWebpay(
                new ConfirmarPagoWebpayRequest(15L, "tok-ok", false, null), 1L, true);
        assertEquals(501L, aprobado.pagoId());
        assertEquals("APROBADO", aprobado.estadoPago());
        assertEquals("WEBPAY", aprobado.metodoPago());
        assertNotNull(aprobado.numeroBoleta());
        assertEquals(new BigDecimal("24800.00"), aprobado.monto());

        when(webpayClient.confirmarTransaccion("tok-fail")).thenReturn(new WebpayClient.WebpayConfirmacionResult(
                false, new BigDecimal("24800.00"), "BEL-15-EEFF0011", "FAILED", -1));
        var rechazado = service.confirmarPagoWebpay(
                new ConfirmarPagoWebpayRequest(15L, "tok-fail", false, null), 1L, true);
        assertEquals("RECHAZADO", rechazado.estadoPago());
        assertNull(rechazado.numeroBoleta());
        verify(recursosClient, org.mockito.Mockito.times(2))
                .validarAdministradorEmpresaPago(1L, traslado.getPasajeros());

        // Rechaza monto arbitrario ingresado manualmente por el administrador
        when(trasladoRepo.findById(15L)).thenReturn(Optional.of(traslado));
        ResponseStatusException montoArbitrario = assertThrows(ResponseStatusException.class,
                () -> service.iniciarPagoWebpay(
                        new IniciarPagoWebpayRequest(15L, new BigDecimal("1000.00"), null), 1L, true));
        assertEquals(400, montoArbitrario.getStatusCode().value());
    }

    @Test
    void evaluacionServiceValidaEstadoDuplicadoPermisosYRecalculaPromedio() throws Exception {
        TrasladoRepository trasladoRepo = mock(TrasladoRepository.class);
        TrasladoService trasladoService = mock(TrasladoService.class);
        EvaluacionRepository evalRepo = mock(EvaluacionRepository.class);
        EvaluacionService service = new EvaluacionService(trasladoRepo, trasladoService, evalRepo);

        Traslado traslado = crearTraslado(30L, 7L, 20L);
        when(trasladoRepo.findByIdForUpdate(30L)).thenReturn(Optional.of(traslado));

        var req = new EvaluacionRequest(5, "  Excelente conductor  ");

        ResponseStatusException sinPermiso = assertThrows(ResponseStatusException.class,
                () -> service.evaluar(30L, req, 20L, false));
        assertEquals(403, sinPermiso.getStatusCode().value());

        when(trasladoService.estadoActual(traslado)).thenReturn("EN_CURSO");
        ResponseStatusException noFinalizado = assertThrows(ResponseStatusException.class,
                () -> service.evaluar(30L, req, 7L, false));
        assertEquals(409, noFinalizado.getStatusCode().value());

        when(trasladoService.estadoActual(traslado)).thenReturn("FINALIZADO");
        when(evalRepo.existsByTraslado_Id(30L)).thenReturn(true);
        ResponseStatusException yaEvaluado = assertThrows(ResponseStatusException.class,
                () -> service.evaluar(30L, req, 7L, false));
        assertEquals(409, yaEvaluado.getStatusCode().value());

        when(evalRepo.existsByTraslado_Id(30L)).thenReturn(false);
        when(evalRepo.saveAndFlush(any(Evaluacion.class))).thenAnswer(invocation -> {
            Evaluacion ev = invocation.getArgument(0);
            setField(ev, "id", 88L);
            return ev;
        });
        when(evalRepo.contarEvaluacionesPorConductor(20L)).thenReturn(3L);
        when(evalRepo.promedioCalificacionPorConductor(20L)).thenReturn(4.6666667);

        var respuesta = service.evaluar(30L, req, 7L, false);
        assertEquals(88L, respuesta.evaluacionId());
        assertEquals(5, respuesta.calificacion());
        assertEquals("Excelente conductor", respuesta.comentario());
        assertEquals(4.67, respuesta.promedioCalificacionConductor());
        assertEquals(3L, respuesta.totalEvaluacionesConductor());
    }

    private Traslado crearTraslado(Long id, Long solicitanteId, Long conductorId) {
        Ubicacion origen = new Ubicacion(1L, "Origen", null, null);
        Ubicacion destino = new Ubicacion(2L, "Destino", null, null);
        Traslado traslado = new Traslado(
                solicitanteId, origen, destino,
                OffsetDateTime.now(ZoneOffset.UTC).plusHours(2),
                OffsetDateTime.now(ZoneOffset.UTC).plusHours(3),
                null, Set.of(101L));
        traslado.asignar(conductorId, 50L);
        try {
            setField(traslado, "id", id);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return traslado;
    }

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
