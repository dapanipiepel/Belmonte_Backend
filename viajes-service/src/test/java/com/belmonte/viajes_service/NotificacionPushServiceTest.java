package com.belmonte.viajes_service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.belmonte.viajes_service.service.DispositivosUsuariosClient;
import com.belmonte.viajes_service.service.NotificacionPushEvento;
import com.belmonte.viajes_service.service.NotificacionPushService;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.MulticastMessage;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class NotificacionPushServiceTest {
    @Test
    void fetchesActiveTokensAndSendsNotificationAndData() throws Exception {
        FirebaseMessaging messaging = mock(FirebaseMessaging.class);
        DispositivosUsuariosClient devices = mock(DispositivosUsuariosClient.class);
        when(devices.tokensActivos(41L)).thenReturn(List.of("token-a", "token-b"));
        when(devices.tokensActivos(42L)).thenReturn(List.of("token-b", "token-c"));
        when(messaging.sendEachForMulticast(org.mockito.ArgumentMatchers.any(MulticastMessage.class)))
                .thenReturn(mock(BatchResponse.class));
        NotificacionPushService service = new NotificacionPushService(Optional.of(messaging), devices);

        service.enviar(new NotificacionPushEvento(
                List.of(41L, 42L), 123L, "ASIGNADO",
                "Nuevo traslado asignado", "Origen: A; destino: B"));

        verify(devices).tokensActivos(41L);
        verify(devices).tokensActivos(42L);
        verify(messaging).sendEachForMulticast(
                org.mockito.ArgumentMatchers.any(MulticastMessage.class));
    }

    @Test
    void doesNothingWhenFirebaseIsNotConfigured() {
        DispositivosUsuariosClient devices = mock(DispositivosUsuariosClient.class);
        NotificacionPushService service = new NotificacionPushService(Optional.empty(), devices);

        service.enviar(new NotificacionPushEvento(
                List.of(41L), 123L, "CANCELADO", "Traslado cancelado", "Cancelado"));

        verifyNoInteractions(devices);
    }

    @Test
    void absorbsFirebaseFailuresAfterTheBusinessTransaction() throws Exception {
        FirebaseMessaging messaging = mock(FirebaseMessaging.class);
        DispositivosUsuariosClient devices = mock(DispositivosUsuariosClient.class);
        when(devices.tokensActivos(41L)).thenReturn(List.of("token-a"));
        doThrow(new IllegalStateException("firebase unavailable"))
                .when(messaging)
                .sendEachForMulticast(org.mockito.ArgumentMatchers.any(MulticastMessage.class));
        NotificacionPushService service = new NotificacionPushService(Optional.of(messaging), devices);

        service.enviar(new NotificacionPushEvento(
                List.of(41L), 123L, "FINALIZADO", "Actualización de traslado", "Finalizado"));

        verify(messaging).sendEachForMulticast(
                org.mockito.ArgumentMatchers.any(MulticastMessage.class));
    }
}
