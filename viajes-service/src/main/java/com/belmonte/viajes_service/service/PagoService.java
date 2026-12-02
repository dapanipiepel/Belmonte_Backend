package com.belmonte.viajes_service.service;

import com.belmonte.viajes_service.dto.ConfirmarPagoWebpayRequest;
import com.belmonte.viajes_service.dto.IniciarPagoWebpayRequest;
import com.belmonte.viajes_service.dto.IniciarPagoWebpayResponse;
import com.belmonte.viajes_service.dto.PagoResponse;
import com.belmonte.viajes_service.model.EstadoPago;
import com.belmonte.viajes_service.model.MetodoPago;
import com.belmonte.viajes_service.model.Pago;
import com.belmonte.viajes_service.model.Traslado;
import com.belmonte.viajes_service.repository.EstadoPagoRepository;
import com.belmonte.viajes_service.repository.MetodoPagoRepository;
import com.belmonte.viajes_service.repository.PagoRepository;
import com.belmonte.viajes_service.repository.TrasladoRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PagoService {
    private static final String METODO_WEBPAY = "WEBPAY";
    private static final String ESTADO_APROBADO = "APROBADO";
    private static final String ESTADO_RECHAZADO = "RECHAZADO";

    private final TrasladoRepository trasladoRepository;
    private final TrasladoService trasladoService;
    private final PagoRepository pagoRepository;
    private final MetodoPagoRepository metodoPagoRepository;
    private final EstadoPagoRepository estadoPagoRepository;
    private final ValidacionRecursosClient validacionRecursosClient;
    private final WebpayClient webpayClient;
    private final TarifaTrasladoService tarifaService;
    private final String defaultReturnUrl;

    @Autowired
    public PagoService(
            TrasladoRepository trasladoRepository,
            TrasladoService trasladoService,
            PagoRepository pagoRepository,
            MetodoPagoRepository metodoPagoRepository,
            EstadoPagoRepository estadoPagoRepository,
            ValidacionRecursosClient validacionRecursosClient,
            WebpayClient webpayClient,
            TarifaTrasladoService tarifaService,
            @Value("${webpay.default-return-url:http://localhost:8080/api/pagos/webpay/retorno}") String defaultReturnUrl) {
        this.trasladoRepository = trasladoRepository;
        this.trasladoService = trasladoService;
        this.pagoRepository = pagoRepository;
        this.metodoPagoRepository = metodoPagoRepository;
        this.estadoPagoRepository = estadoPagoRepository;
        this.validacionRecursosClient = validacionRecursosClient;
        this.webpayClient = webpayClient;
        this.tarifaService = tarifaService;
        this.defaultReturnUrl = defaultReturnUrl;
    }

    public PagoService(
            TrasladoRepository trasladoRepository,
            TrasladoService trasladoService,
            PagoRepository pagoRepository,
            MetodoPagoRepository metodoPagoRepository,
            EstadoPagoRepository estadoPagoRepository,
            ValidacionRecursosClient validacionRecursosClient,
            WebpayClient webpayClient,
            String defaultReturnUrl) {
        this(trasladoRepository, trasladoService, pagoRepository, metodoPagoRepository, estadoPagoRepository,
                validacionRecursosClient, webpayClient, TarifaTrasladoService.conValoresPorDefecto(), defaultReturnUrl);
    }

    @Transactional(readOnly = true)
    public IniciarPagoWebpayResponse iniciarPagoWebpay(
            IniciarPagoWebpayRequest request, Long usuarioId, boolean esAdministrador) {
        if (!esAdministrador) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Solo administradores de empresa pueden iniciar pagos");
        }
        Traslado traslado = trasladoRepository.findById(request.trasladoId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Traslado no encontrado"));

        validacionRecursosClient.validarAdministradorEmpresaPago(usuarioId, traslado.getPasajeros());
        validarElegibilidadPago(traslado);

        String returnUrl = resolverReturnUrl(request.returnUrl());
        BigDecimal monto = resolverMontoAutorizadoTraslado(traslado);
        validarMontoClienteSiInformado(request.monto(), monto);

        String sufijo = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        String buyOrder = "BEL-" + traslado.getId() + "-" + sufijo;
        String sessionId = "SES-" + usuarioId + "-" + sufijo;

        WebpayClient.WebpayInicioResult inicio = webpayClient.iniciarTransaccion(
                buyOrder, sessionId, monto.setScale(0, RoundingMode.HALF_UP), returnUrl);

        return new IniciarPagoWebpayResponse(
                traslado.getId(),
                monto,
                buyOrder,
                sessionId,
                inicio.url(),
                inicio.token(),
                webpayClient.getAmbiente());
    }

    @Transactional
    public PagoResponse confirmarPagoWebpay(
            ConfirmarPagoWebpayRequest request, Long usuarioId, boolean esAdministrador) {
        if (!esAdministrador) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Solo administradores de empresa pueden confirmar pagos");
        }
        Traslado traslado = trasladoRepository.findByIdForUpdate(request.trasladoId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Traslado no encontrado"));

        validacionRecursosClient.validarAdministradorEmpresaPago(usuarioId, traslado.getPasajeros());
        validarElegibilidadPago(traslado);

        BigDecimal montoAutorizado = resolverMontoAutorizadoTraslado(traslado);
        validarMontoClienteSiInformado(request.monto(), montoAutorizado);

        MetodoPago metodoWebpay = metodoPagoRepository.findByCodigo(METODO_WEBPAY)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Metodo de pago WEBPAY no configurado"));
        EstadoPago estadoAprobado = estadoPagoRepository.findByCodigo(ESTADO_APROBADO)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Estado de pago APROBADO no configurado"));
        EstadoPago estadoRechazado = estadoPagoRepository.findByCodigo(ESTADO_RECHAZADO)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Estado de pago RECHAZADO no configurado"));

        OffsetDateTime ahora = OffsetDateTime.now(ZoneOffset.UTC);

        if (Boolean.TRUE.equals(request.cancelado())) {
            Pago pagoRechazado = pagoRepository.saveAndFlush(new Pago(
                    traslado, metodoWebpay, estadoRechazado, montoAutorizado, null, ahora));
            return PagoResponse.from(pagoRechazado);
        }

        if (request.tokenWs() == null || request.tokenWs().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Debe proporcionar tokenWs para confirmar el pago");
        }

        WebpayClient.WebpayConfirmacionResult confirmacion = webpayClient.confirmarTransaccion(
                request.tokenWs().trim());

        String prefijoOrden = "BEL-" + traslado.getId() + "-";
        if (confirmacion.buyOrder() != null && !confirmacion.buyOrder().isBlank()
                && !confirmacion.buyOrder().startsWith(prefijoOrden)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La transaccion Webpay no corresponde al traslado indicado");
        }

        if (confirmacion.monto() != null && confirmacion.monto().compareTo(montoAutorizado) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El monto confirmado por Webpay no coincide con la tarifa calculada del traslado");
        }

        if (confirmacion.aprobado()) {
            Pago pago = pagoRepository.saveAndFlush(new Pago(
                    traslado, metodoWebpay, estadoAprobado, montoAutorizado, null, ahora));
            String numeroBoleta = String.format("BOL-%d-%06d", ahora.getYear(), pago.getId());
            pago.asignarNumeroBoleta(numeroBoleta);
            pago = pagoRepository.saveAndFlush(pago);
            return PagoResponse.from(pago);
        }

        Pago pagoRechazado = pagoRepository.saveAndFlush(new Pago(
                traslado, metodoWebpay, estadoRechazado, montoAutorizado, null, ahora));
        return PagoResponse.from(pagoRechazado);
    }

    private void validarElegibilidadPago(Traslado traslado) {
        String estadoActual = trasladoService.estadoActual(traslado);
        if ("CANCELADO".equals(estadoActual)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un traslado cancelado no es elegible para pago");
        }
        if (pagoRepository.existsByTraslado_IdAndEstadoPago_Codigo(traslado.getId(), ESTADO_APROBADO)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El traslado ya posee un pago aprobado");
        }
    }

    private String resolverReturnUrl(String returnUrl) {
        String url = (returnUrl == null || returnUrl.isBlank()) ? defaultReturnUrl : returnUrl.trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "returnUrl invalida");
        }
        return url;
    }

    private BigDecimal resolverMontoAutorizadoTraslado(Traslado traslado) {
        Long persistido = traslado.getMontoCalculado();
        long montoClp = (persistido != null && persistido > 0)
                ? persistido
                : tarifaService.recalcular(traslado, null).montoCalculado();
        return BigDecimal.valueOf(montoClp).setScale(2, RoundingMode.HALF_UP);
    }

    private void validarMontoClienteSiInformado(BigDecimal montoCliente, BigDecimal montoAutorizado) {
        if (montoCliente == null) {
            return;
        }
        if (montoCliente.compareTo(BigDecimal.ZERO) <= 0 || montoCliente.compareTo(montoAutorizado) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El monto informado no coincide con la tarifa calculada del traslado");
        }
    }
}
