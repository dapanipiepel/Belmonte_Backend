package com.belmonte.viajes_service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.belmonte.viajes_service.service.DispositivosUsuariosClient;
import com.belmonte.viajes_service.service.NotificacionPushEvento;
import com.belmonte.viajes_service.service.NotificacionPushOutboxTransactions;
import com.belmonte.viajes_service.service.NotificacionPushService;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.SendResponse;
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
        verify(devices, never()).desactivarTokens(any());
    }

    @Test
    void leavesEventsInPersistentOutboxWhenFirebaseIsNotConfigured() {
        DispositivosUsuariosClient devices = mock(DispositivosUsuariosClient.class);
        NotificacionPushOutboxTransactions outbox = mock(NotificacionPushOutboxTransactions.class);

        new NotificacionPushService(Optional.empty(), devices, outbox).procesarPendientes();

        verifyNoInteractions(devices, outbox);
    }

    @Test
    void schedulesRetryWithUnsentTokensWhenFirebaseThrows() throws Exception {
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

        verify(outbox).programarReintento("event-1", "claim-1", 3, "IllegalStateException", List.of("token-a"));
    }

    @Test
    void prunesPermanentInvalidTokenAndMarksSentWithoutRetryingHealthyTokens() throws Exception {
        FirebaseMessaging messaging = mock(FirebaseMessaging.class);
        DispositivosUsuariosClient devices = mock(DispositivosUsuariosClient.class);
        NotificacionPushOutboxTransactions outbox = mock(NotificacionPushOutboxTransactions.class);
        var claim = new NotificacionPushOutboxTransactions.Reclamo("event-1", "claim-1", 1, evento());
        when(outbox.buscarDisponibles()).thenReturn(List.of("event-1"));
        when(outbox.reclamar("event-1")).thenReturn(claim);
        when(devices.tokensActivos(41L)).thenReturn(List.of("token-ok", "token-unregistered"));
        when(devices.tokensActivos(42L)).thenReturn(List.of());

        List<SendResponse> responses = List.of(
                okResponse(),
                errorResponse(MessagingErrorCode.UNREGISTERED));
        BatchResponse batch = mock(BatchResponse.class);
        when(batch.getResponses()).thenReturn(responses);
        when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(batch);

        new NotificacionPushService(Optional.of(messaging), devices, outbox).procesarPendientes();

        verify(devices).desactivarTokens(List.of("token-unregistered"));
        verify(outbox).marcarEnviada("event-1", "claim-1");
        verify(outbox, never()).programarReintento(any(), any(), any(Integer.class), any(), any());
    }

    @Test
    void retriesOnlyTransientFailedTokensAndPrunesPermanentErrors() throws Exception {
        FirebaseMessaging messaging = mock(FirebaseMessaging.class);
        DispositivosUsuariosClient devices = mock(DispositivosUsuariosClient.class);
        NotificacionPushOutboxTransactions outbox = mock(NotificacionPushOutboxTransactions.class);
        var claim = new NotificacionPushOutboxTransactions.Reclamo("event-1", "claim-1", 2, evento());
        when(outbox.buscarDisponibles()).thenReturn(List.of("event-1"));
        when(outbox.reclamar("event-1")).thenReturn(claim);
        when(devices.tokensActivos(41L)).thenReturn(List.of("token-ok", "token-invalid", "token-transient"));
        when(devices.tokensActivos(42L)).thenReturn(List.of());

        List<SendResponse> responses = List.of(
                okResponse(),
                errorResponse(MessagingErrorCode.INVALID_ARGUMENT),
                errorResponse(MessagingErrorCode.UNAVAILABLE));
        BatchResponse batch = mock(BatchResponse.class);
        when(batch.getResponses()).thenReturn(responses);
        when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(batch);

        new NotificacionPushService(Optional.of(messaging), devices, outbox).procesarPendientes();

        verify(devices).desactivarTokens(List.of("token-invalid"));
        verify(outbox).programarReintento("event-1", "claim-1", 2, "UNAVAILABLE", List.of("token-transient"));
        verify(outbox, never()).marcarEnviada(any(), any());
    }

    @Test
    void retryUsesStoredPendingTokensWithoutQueryingAllUserDevices() throws Exception {
        FirebaseMessaging messaging = mock(FirebaseMessaging.class);
        DispositivosUsuariosClient devices = mock(DispositivosUsuariosClient.class);
        NotificacionPushOutboxTransactions outbox = mock(NotificacionPushOutboxTransactions.class);
        var claim = new NotificacionPushOutboxTransactions.Reclamo(
                "event-1", "claim-2", 2, evento(), List.of("token-transient"));
        when(outbox.buscarDisponibles()).thenReturn(List.of("event-1"));
        when(outbox.reclamar("event-1")).thenReturn(claim);

        List<SendResponse> responses = List.of(okResponse());
        BatchResponse batch = mock(BatchResponse.class);
        when(batch.getResponses()).thenReturn(responses);
        when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(batch);

        new NotificacionPushService(Optional.of(messaging), devices, outbox).procesarPendientes();

        verify(devices, never()).tokensActivos(any());
        verify(outbox).marcarEnviada("event-1", "claim-2");
    }

    @Test
    void marksEventFailedWhenAllTokensHavePermanentErrors() throws Exception {
        FirebaseMessaging messaging = mock(FirebaseMessaging.class);
        DispositivosUsuariosClient devices = mock(DispositivosUsuariosClient.class);
        NotificacionPushOutboxTransactions outbox = mock(NotificacionPushOutboxTransactions.class);
        var claim = new NotificacionPushOutboxTransactions.Reclamo("event-1", "claim-1", 1, evento());
        when(outbox.buscarDisponibles()).thenReturn(List.of("event-1"));
        when(outbox.reclamar("event-1")).thenReturn(claim);
        when(devices.tokensActivos(41L)).thenReturn(List.of("token-dead-1"));
        when(devices.tokensActivos(42L)).thenReturn(List.of("token-dead-2"));

        List<SendResponse> responses = List.of(
                errorResponse(MessagingErrorCode.UNREGISTERED),
                errorResponse(MessagingErrorCode.INVALID_ARGUMENT));
        BatchResponse batch = mock(BatchResponse.class);
        when(batch.getResponses()).thenReturn(responses);
        when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(batch);

        new NotificacionPushService(Optional.of(messaging), devices, outbox).procesarPendientes();

        verify(devices).desactivarTokens(List.of("token-dead-1", "token-dead-2"));
        verify(outbox).marcarFallida("event-1", "claim-1", "Tokens FCM invalidos o no registrados");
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

    private SendResponse okResponse() {
        SendResponse response = mock(SendResponse.class);
        when(response.isSuccessful()).thenReturn(true);
        return response;
    }

    private SendResponse errorResponse(MessagingErrorCode code) {
        SendResponse response = mock(SendResponse.class);
        FirebaseMessagingException ex = mock(FirebaseMessagingException.class);
        when(ex.getMessagingErrorCode()).thenReturn(code);
        when(response.isSuccessful()).thenReturn(false);
        when(response.getException()).thenReturn(ex);
        return response;
    }

    private NotificacionPushEvento evento() {
        return new NotificacionPushEvento(
                List.of(41L, 42L), 123L, "ASIGNADO",
                "Nuevo traslado asignado", "Origen: A; destino: B");
    }
}
