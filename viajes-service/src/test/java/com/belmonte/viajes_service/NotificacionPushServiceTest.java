package com.belmonte.viajes_service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.belmonte.viajes_service.service.DispositivosUsuariosClient;
import com.belmonte.viajes_service.service.NotificacionPushEvento;
import com.belmonte.viajes_service.service.NotificacionPushOutboxTransactions;
import com.belmonte.viajes_service.service.NotificacionPushService;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.MulticastMessage;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class NotificacionPushServiceTest {
    @Test
    void deliversClaimedOutboxEventAndMarksItSent() throws Exception {
        FirebaseMessaging messaging = mock(FirebaseMessaging.class);
        DispositivosUsuariosClient devices = mock(DispositivosUsuariosClient.class);
        NotificacionPushOutboxTransactions outbox = mock(NotificacionPushOutboxTransactions.class);
        var event = evento();
        var claim = new NotificacionPushOutboxTransactions.Reclamo("event-1", "claim-1", 1, event);
        when(outbox.buscarDisponibles()).thenReturn(List.of("event-1"));
        when(outbox.reclamar("event-1")).thenReturn(claim);
        when(devices.tokensActivos(41L)).thenReturn(List.of("token-a", "token-b"));
        when(devices.tokensActivos(42L)).thenReturn(List.of("token-b", "token-c"));
        when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(mock(BatchResponse.class));

        new NotificacionPushService(Optional.of(messaging), devices, outbox).procesarPendientes();

        verify(devices).tokensActivos(41L);
        verify(devices).tokensActivos(42L);
        verify(messaging).sendEachForMulticast(any(MulticastMessage.class));
        verify(outbox).marcarEnviada("event-1", "claim-1");
    }

    @Test
    void leavesEventsInPersistentOutboxWhenFirebaseIsNotConfigured() {
        DispositivosUsuariosClient devices = mock(DispositivosUsuariosClient.class);
        NotificacionPushOutboxTransactions outbox = mock(NotificacionPushOutboxTransactions.class);

        new NotificacionPushService(Optional.empty(), devices, outbox).procesarPendientes();

        verifyNoInteractions(devices, outbox);
    }

    @Test
    void schedulesRetryInsteadOfDroppingEventWhenFirebaseFails() throws Exception {
        FirebaseMessaging messaging = mock(FirebaseMessaging.class);
        DispositivosUsuariosClient devices = mock(DispositivosUsuariosClient.class);
        NotificacionPushOutboxTransactions outbox = mock(NotificacionPushOutboxTransactions.class);
        var claim = new NotificacionPushOutboxTransactions.Reclamo("event-1", "claim-1", 3, evento());
        when(outbox.buscarDisponibles()).thenReturn(List.of("event-1"));
        when(outbox.reclamar("event-1")).thenReturn(claim);
        when(devices.tokensActivos(41L)).thenReturn(List.of("token-a"));
        when(devices.tokensActivos(42L)).thenReturn(List.of());
        doThrow(new IllegalStateException("firebase unavailable"))
                .when(messaging).sendEachForMulticast(any(MulticastMessage.class));

        new NotificacionPushService(Optional.of(messaging), devices, outbox).procesarPendientes();

        verify(outbox).programarReintento("event-1", "claim-1", 3, "IllegalStateException");
    }

    @Test
    void staleClaimDoesNotAttemptToDeliver() {
        FirebaseMessaging messaging = mock(FirebaseMessaging.class);
        DispositivosUsuariosClient devices = mock(DispositivosUsuariosClient.class);
        NotificacionPushOutboxTransactions outbox = mock(NotificacionPushOutboxTransactions.class);
        when(outbox.buscarDisponibles()).thenReturn(List.of("event-1"));
        when(outbox.reclamar("event-1")).thenReturn(null);

        new NotificacionPushService(Optional.of(messaging), devices, outbox).procesarPendientes();

        verifyNoInteractions(devices, messaging);
    }

    private NotificacionPushEvento evento() {
        return new NotificacionPushEvento(
                List.of(41L, 42L), 123L, "ASIGNADO",
                "Nuevo traslado asignado", "Origen: A; destino: B");
    }
}
