package com.encoretickets.booking.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

class ReservationRepositoryTest {

    private static final Instant EXPIRES_AT = Instant.parse("2026-01-01T10:02:00Z");

    private final ReservationRepository repository = new ReservationRepository();

    @Test
    void holdsAFreeSeat() {
        Optional<Reservation> held = repository.hold("evt-001", 10, EXPIRES_AT);

        assertThat(held).isPresent();
        assertThat(held.get().status()).isEqualTo(ReservationStatus.HELD);
        assertThat(held.get().expiresAt()).isEqualTo(EXPIRES_AT);
    }

    @Test
    void rejectsASeatThatIsAlreadyHeld() {
        repository.hold("evt-001", 10, EXPIRES_AT);

        Optional<Reservation> second = repository.hold("evt-001", 10, EXPIRES_AT);

        assertThat(second).isEmpty();
    }

    @Test
    void sameSeatNumberInAnotherEventIsAvailable() {
        repository.hold("evt-001", 10, EXPIRES_AT);

        Optional<Reservation> otherEvent = repository.hold("evt-002", 10, EXPIRES_AT);

        assertThat(otherEvent).isPresent();
    }

    @Test
    void releasedSeatCanBeHeldAgain() {
        Reservation first = repository.hold("evt-001", 10, EXPIRES_AT).orElseThrow();

        repository.releaseSeat(first);

        assertThat(repository.hold("evt-001", 10, EXPIRES_AT)).isPresent();
    }

    @Test
    void releasingAnOldReservationDoesNotFreeASeatHeldByAnotherOne() {
        Reservation first = repository.hold("evt-001", 10, EXPIRES_AT).orElseThrow();
        repository.releaseSeat(first);
        repository.hold("evt-001", 10, EXPIRES_AT).orElseThrow();

        repository.releaseSeat(first);

        assertThat(repository.hold("evt-001", 10, EXPIRES_AT)).isEmpty();
    }

    @Test
    void onlyOneOfManyConcurrentRequestsHoldsTheSameSeat() throws Exception {
        int threads = 50;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch startSignal = new CountDownLatch(1);
        List<Future<Optional<Reservation>>> results = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            results.add(executor.submit(() -> {
                startSignal.await();
                return repository.hold("evt-001", 10, EXPIRES_AT);
            }));
        }
        startSignal.countDown();

        int successes = 0;
        for (Future<Optional<Reservation>> result : results) {
            if (result.get().isPresent()) {
                successes++;
            }
        }
        executor.shutdown();

        assertThat(successes).isEqualTo(1);
    }
}