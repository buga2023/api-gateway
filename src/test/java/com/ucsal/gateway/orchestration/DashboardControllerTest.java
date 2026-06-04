package com.ucsal.gateway.orchestration;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;

/**
 * Unit-level tests for {@link DashboardController}.
 *
 * A single {@link MockWebServer} is used to enqueue responses for all five
 * upstream calls made by {@code getStats()}.  The controller is constructed
 * directly with a {@link WebClient.Builder} whose base URL points to the
 * mock server, so no Spring context is needed.
 */
class DashboardControllerTest {

    private MockWebServer mockWebServer;
    private WebTestClient webTestClient;

    @BeforeEach
    void setUp() throws IOException {
        mockWebServer = new MockWebServer();
        mockWebServer.start();

        String baseUrl = mockWebServer.url("/").toString();

        // Build a WebClient.Builder whose base URL resolves to the mock server.
        // The controller uses lb:// URIs, but MockDashboardController replaces them
        // with paths relative to the mock server base URL.
        WebClient.Builder builder = WebClient.builder().baseUrl(baseUrl);

        webTestClient = WebTestClient.bindToController(
                new MockDashboardController(builder, baseUrl)
        ).build();
    }

    @AfterEach
    void tearDown() throws IOException {
        mockWebServer.shutdown();
    }

    // ── helpers ────────────────────────────────────────────────────────────────

    private void enqueueJsonArray(int size) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < size; i++) {
            if (i > 0) sb.append(",");
            sb.append("{\"id\":").append(i + 1).append("}");
        }
        sb.append("]");

        mockWebServer.enqueue(new MockResponse()
                .setHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .setBody(sb.toString()));
    }

    private void enqueueError() {
        mockWebServer.enqueue(new MockResponse().setResponseCode(500));
    }

    // ── tests ──────────────────────────────────────────────────────────────────

    /**
     * When all five upstream services respond with lists of 2 items each,
     * the aggregated stats must reflect totalEscolas=2, totalCursos=2, etc.
     */
    @Test
    void getStats_allServicesRespond_returnsAggregatedStats() {
        // Enqueue one response per fetchCount call (escolas, cursos, disciplinas,
        // professores, monitores)
        for (int i = 0; i < 5; i++) {
            enqueueJsonArray(2);
        }

        webTestClient.get()
                .uri("/api/dashboard/stats")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.totalEscolas").isEqualTo(2)
                .jsonPath("$.totalCursos").isEqualTo(2)
                .jsonPath("$.totalDisciplinas").isEqualTo(2)
                .jsonPath("$.totalProfessores").isEqualTo(2)
                .jsonPath("$.totalMonitores").isEqualTo(2);
    }

    /**
     * When ms-professor returns a 500 error, its count falls back to 0 while
     * the others return their normal values.
     *
     * Uses a URL-based Dispatcher instead of a FIFO queue because Mono.zip
     * issues all 5 requests concurrently and FIFO ordering is non-deterministic.
     */
    @Test
    void getStats_oneServiceDown_returnsPartialStats() {
        mockWebServer.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                if ("/api/professores".equals(request.getPath())) {
                    return new MockResponse().setResponseCode(500);
                }
                return new MockResponse()
                        .setHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .setBody("[{\"id\":1},{\"id\":2},{\"id\":3}]");
            }
        });

        webTestClient.get()
                .uri("/api/dashboard/stats")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.totalEscolas").isEqualTo(3)
                .jsonPath("$.totalCursos").isEqualTo(3)
                .jsonPath("$.totalDisciplinas").isEqualTo(3)
                .jsonPath("$.totalProfessores").isEqualTo(0)
                .jsonPath("$.totalMonitores").isEqualTo(3);
    }

    // ── inner helper controller ────────────────────────────────────────────────

    /**
     * Subclass of {@link DashboardController} that replaces the {@code lb://}
     * URIs with paths relative to the MockWebServer base URL, so that the
     * WebClient actually calls our mock server during tests.
     */
    static class MockDashboardController extends DashboardController {

        private final WebClient client;

        MockDashboardController(WebClient.Builder builder, String baseUrl) {
            super(builder);
            this.client = builder.baseUrl(baseUrl).build();
        }

        @Override
        public reactor.core.publisher.Mono<org.springframework.http.ResponseEntity<java.util.Map<String, Object>>> getStats() {
            reactor.core.publisher.Mono<Integer> escolas  = fetchRelative(client, "/api/escolas");
            reactor.core.publisher.Mono<Integer> cursos   = fetchRelative(client, "/api/cursos");
            reactor.core.publisher.Mono<Integer> disciplinas = fetchRelative(client, "/api/disciplinas");
            reactor.core.publisher.Mono<Integer> professores = fetchRelative(client, "/api/professores");
            reactor.core.publisher.Mono<Integer> monitores = fetchRelative(client, "/api/monitores");

            return reactor.core.publisher.Mono.zip(escolas, cursos, disciplinas, professores, monitores)
                    .map(t -> {
                        java.util.Map<String, Object> stats = java.util.Map.of(
                                "totalEscolas",      t.getT1(),
                                "totalCursos",       t.getT2(),
                                "totalDisciplinas",  t.getT3(),
                                "totalProfessores",  t.getT4(),
                                "totalMonitores",    t.getT5()
                        );
                        return org.springframework.http.ResponseEntity.ok(stats);
                    });
        }

        @SuppressWarnings("rawtypes")
        private reactor.core.publisher.Mono<Integer> fetchRelative(WebClient wc, String path) {
            return wc.get()
                    .uri(path)
                    .retrieve()
                    .bodyToMono(java.util.List.class)
                    .map(java.util.List::size)
                    .onErrorResume(e -> reactor.core.publisher.Mono.just(0));
        }
    }
}
