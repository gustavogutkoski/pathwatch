package com.encoretickets.booking.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpServer;

class EventCatalogClientTest {

    private static final Duration TIMEOUT = Duration.ofMillis(300);

    private HttpServer server;
    private EventCatalogClient client;

    @BeforeEach
    void startFakeCatalog() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.start();
        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        client = new EventCatalogClient(RestClient.builder(), baseUrl, TIMEOUT);
    }

    @AfterEach
    void stopFakeCatalog() {
        server.stop(0);
    }

    @Test
    void returnsTheEventAndIgnoresFieldsItDoesNotNeed() {
        respond("/events/evt-001", 200, """
                {"id":"evt-001","name":"Some Show","venue":"Arena","totalSeats":100}
                """);

        assertThat(client.findEvent("evt-001"))
                .contains(new CatalogEvent("evt-001", 100));
    }

    @Test
    void returnsEmptyWhenTheEventDoesNotExist() {
        respond("/events/evt-999", 404, "{}");

        assertThat(client.findEvent("evt-999")).isEmpty();
    }

    @Test
    void treatsServerErrorsAsCatalogUnavailable() {
        respond("/events/evt-001", 500, "{}");

        assertThatThrownBy(() -> client.findEvent("evt-001"))
                .isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void givesUpAfterTheTimeout() {
        server.createContext("/events/evt-001", exchange -> {
            try {
                Thread.sleep(2_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.findEvent("evt-001"))
                .isInstanceOf(CatalogUnavailableException.class);
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(elapsed).isLessThan(Duration.ofSeconds(1));
    }

    @Test
    void treatsAnUnreachableCatalogAsUnavailable() {
        server.stop(0);

        assertThatThrownBy(() -> client.findEvent("evt-001"))
                .isInstanceOf(CatalogUnavailableException.class);
    }

    private void respond(String path, int status, String body) {
        server.createContext(path, exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
    }
}