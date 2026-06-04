package com.ucsal.gateway.filter;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@Component
public class AuditFilter implements GlobalFilter, Ordered {

    private final WebClient webClient;

    public AuditFilter(WebClient.Builder webClientBuilder) {
        this.webClient = webClientBuilder.build();
    }

    @Override
    public int getOrder() {
        return 1;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return chain.filter(exchange).then(
                Mono.fromRunnable(() -> sendAuditLog(exchange))
                        .subscribeOn(Schedulers.boundedElastic())
                        .then()
        );
    }

    private void sendAuditLog(ServerWebExchange exchange) {
        String path = exchange.getRequest().getURI().getPath();
        HttpMethod method = exchange.getRequest().getMethod();
        String usuario = exchange.getRequest().getHeaders().getFirst("X-Auth-User");
        Integer statusCode = exchange.getResponse().getStatusCode() != null
                ? exchange.getResponse().getStatusCode().value()
                : 500;

        String servico = resolveServico(path);

        Map<String, Object> payload = new HashMap<>();
        payload.put("servico", servico);
        payload.put("metodo", method != null ? method.name() : "UNKNOWN");
        payload.put("rota", path);
        payload.put("usuario", usuario != null ? usuario : "anonimo");
        payload.put("statusCode", statusCode);
        payload.put("timestamp", LocalDateTime.now().toString());

        webClient.post()
                .uri("lb://ms-auditoria/api/auditoria")
                .bodyValue(payload)
                .retrieve()
                .toBodilessEntity()
                .subscribe(
                        response -> log.debug("Log de auditoria enviado para path: {}", path),
                        error -> log.warn("Falha ao enviar log de auditoria para path {}: {}", path, error.getMessage())
                );
    }

    private String resolveServico(String path) {
        if (path.startsWith("/api/auth")) return "ms-seguranca";
        if (path.startsWith("/api/ies") || path.startsWith("/api/escolas")
                || path.startsWith("/api/cursos") || path.startsWith("/api/matrizes")
                || path.startsWith("/api/disciplinas")) return "ms-academico";
        if (path.startsWith("/api/professores")) return "ms-professor";
        if (path.startsWith("/api/monitores") || path.startsWith("/api/relatorios")) return "ms-monitoria";
        if (path.startsWith("/api/auditoria")) return "ms-auditoria";
        if (path.startsWith("/api/dashboard")) return "api-gateway";
        return "api-gateway";
    }
}
