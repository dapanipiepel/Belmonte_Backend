package com.belmonte.usuarios_service.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.ForwardedHeaderFilter;

@Configuration
public class TrustedProxyForwardedHeadersConfig {

    @Bean
    @ConditionalOnProperty(name = "server.forward-headers-strategy", havingValue = "framework")
    public ForwardedHeaderFilter forwardedHeaderFilter(TrustedProxyClientIpResolver clientIpResolver) {
        return new ForwardedHeaderFilter() {
            @Override
            protected boolean shouldNotFilter(HttpServletRequest request) {
                if (!clientIpResolver.esProxyConfiable(request.getRemoteAddr())) {
                    return true;
                }
                return super.shouldNotFilter(request);
            }

            @Override
            protected void doFilterInternal(
                    HttpServletRequest request,
                    HttpServletResponse response,
                    FilterChain filterChain) throws ServletException, IOException {
                String resolvedIp = clientIpResolver.resolverDesdeHeadersSiConfiable(request);
                request.setAttribute(TrustedProxyClientIpResolver.CLIENT_IP_ATTRIBUTE, resolvedIp);
                super.doFilterInternal(request, response, filterChain);
            }
        };
    }
}
