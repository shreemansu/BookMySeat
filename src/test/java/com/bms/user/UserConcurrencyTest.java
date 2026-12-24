package com.bms.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class UserConcurrencyTest {
    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void cleanDb() {
        jdbcTemplate.execute("TRUNCATE TABLE users RESTART IDENTITY CASCADE");
    }

    @Test
    void shouldCreateDistinctUsersConcurrently() throws Exception {
        int threads = 50;
        List<Integer> statuses = runConcurrentRegistrations(threads, i -> "user" + i + "@test.com");

        long createdCount = statuses.stream().filter(s -> s == 201).count();
        Integer dbCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class);

        System.out.printf("Distinct test -> created=%d, dbCount=%d, statuses=%s%n",
                createdCount, dbCount, statuses);

        assertEquals(threads, createdCount);
        assertEquals(threads, dbCount);
    }

    @Test
    void shouldAllowOnlyOneUserWhenSameEmailRacesConcurrently() throws Exception {
        int threads = 20;
        List<Integer> statuses = runConcurrentRegistrations(threads, i -> "same@test.com");

        long createdCount = statuses.stream().filter(s -> s == 201).count();
        long conflictCount = statuses.stream().filter(s -> s == 409).count();
        Integer dbCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class);

        System.out.printf("Duplicate race test -> created(201)=%d, conflict(409)=%d, dbCount=%d, statuses=%s%n",
                createdCount, conflictCount, dbCount, statuses);

        assertEquals(1, createdCount);
        assertEquals(threads - 1, conflictCount);
        assertEquals(1, dbCount);
    }

    private List<Integer> runConcurrentRegistrations(
            int count,
            IntFunction<String> emailGenerator
    ) throws Exception {
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < count; i++) {
                final int idx = i;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();

                    String body = """
                            {"email":"%s","fullName":"User %d"}
                            """.formatted(emailGenerator.apply(idx), idx);

                    HttpRequest request = HttpRequest.newBuilder()
                            .uri(URI.create("http://localhost:" + port + "/api/v1/bms/user/registration"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build();

                    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                    System.out.printf("[req-%02d] %s -> status=%d, body=%s%n",
                            idx, Thread.currentThread(), response.statusCode(), response.body());
                    return response.statusCode();
                }));
            }

            ready.await();
            start.countDown();

            List<Integer> results = new ArrayList<>(count);
            for (Future<Integer> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }
}
