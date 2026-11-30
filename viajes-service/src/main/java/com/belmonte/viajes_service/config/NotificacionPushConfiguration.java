package com.belmonte.viajes_service.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
public class NotificacionPushConfiguration {
    private static final Logger log = LoggerFactory.getLogger(NotificacionPushConfiguration.class);

    @Bean(name = "pushNotificationExecutor")
    public ThreadPoolTaskExecutor pushNotificationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("push-notification-");
        executor.setRejectedExecutionHandler((task, pool) ->
                log.warn("Se omitio una notificacion push porque la cola esta llena"));
        return executor;
    }
}
