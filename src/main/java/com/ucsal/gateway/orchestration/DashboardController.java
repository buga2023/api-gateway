package com.ucsal.gateway.orchestration;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/dashboard")
@Tag(name = "Dashboard", description = "Orquestração de estatísticas consolidadas dos microserviços")
public class DashboardController {

    private final WebClient webClient;

    public DashboardController(WebClient.Builder webClientBuilder) {
        this.webClient = webClientBuilder.build();
    }

    @GetMapping("/stats")
    @Operation(
            summary = "Estatísticas consolidadas",
            description = "Agrega dados de todos os microserviços e retorna um resumo estatístico da plataforma",
            security = @SecurityRequirement(name = "bearerAuth")
    )
    public Mono<ResponseEntity<Map<String, Object>>> getStats() {
        Mono<Integer> totalEscolas = fetchCount("lb://ms-academico/api/escolas");
        Mono<Integer> totalCursos = fetchCount("lb://ms-academico/api/cursos");
        Mono<Integer> totalDisciplinas = fetchCount("lb://ms-academico/api/disciplinas");
        Mono<Integer> totalProfessores = fetchCount("lb://ms-professor/api/professores");
        Mono<Integer> totalMonitores = fetchCount("lb://ms-monitoria/api/monitores");
        Mono<Integer> monitorasEmAndamento = fetchCount("lb://ms-monitoria/api/monitores/em-andamento");
        Mono<Integer> monitorasFinalizadas = fetchCount("lb://ms-monitoria/api/monitores/finalizadas");

        return Mono.zip(totalEscolas, totalCursos, totalDisciplinas, totalProfessores, totalMonitores,
                        monitorasEmAndamento, monitorasFinalizadas)
                .map(tuple -> {
                    Map<String, Object> stats = new java.util.LinkedHashMap<>();
                    stats.put("totalEscolas", tuple.getT1());
                    stats.put("totalCursos", tuple.getT2());
                    stats.put("totalDisciplinas", tuple.getT3());
                    stats.put("totalProfessores", tuple.getT4());
                    stats.put("totalMonitores", tuple.getT5());
                    stats.put("monitorasEmAndamento", tuple.getT6());
                    stats.put("monitorasFinalizadas", tuple.getT7());
                    return ResponseEntity.ok(stats);
                })
                .onErrorResume(error -> {
                    log.error("Erro ao agregar estatísticas do dashboard: {}", error.getMessage());
                    Map<String, Object> errorResponse = Map.of(
                            "error", "Não foi possível agregar todas as estatísticas",
                            "detalhe", error.getMessage()
                    );
                    return Mono.just(ResponseEntity.internalServerError().body(errorResponse));
                });
    }

    private Mono<Integer> fetchCount(String uri) {
        return webClient.get()
                .uri(uri)
                .retrieve()
                .bodyToMono(List.class)
                .map(List::size)
                .onErrorResume(error -> {
                    log.warn("Falha ao buscar dados de {}: {}", uri, error.getMessage());
                    return Mono.just(0);
                });
    }
}
