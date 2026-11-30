package com.belmonte.viajes_service.service;

import java.util.List;

public record NotificacionPushEvento(
        List<Long> usuarioIds,
        Long trasladoId,
        String estado,
        String titulo,
        String cuerpo) {
    public NotificacionPushEvento {
        usuarioIds = List.copyOf(usuarioIds);
    }
}
