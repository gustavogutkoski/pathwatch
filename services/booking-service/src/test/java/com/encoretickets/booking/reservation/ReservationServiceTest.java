package com.encoretickets.booking.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.encoretickets.booking.catalog.CatalogEvent;
import com.encoretickets.booking.catalog.CatalogUnavailableException;
import com.encoretickets.booking.catalog.EventCatalogClient;
import com.encoretickets.booking.reservation.exception.EventNotFoundException;
import com.encoretickets.booking.reservation.exception.InvalidSeatException;
import com.encoretickets.booking.reservation.exception.ReservationExpiredException;
import com.encoretickets.booking.reservation.exception.ReservationNotFoundException;
import com.encoretickets.booking.reservation.exception.SeatUnavailableException;
import com.encoretickets.booking.reservation.metrics.ReservationMetrics;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class ReservationServiceTest {

    private static final Instant START = Instant.parse("2026-01-01T10:00:00Z");
    private static final Duration HOLD_DURATION = Duration.ofMinutes(2);
    private static final String EVENT_ID = "evt-001";

    private final ReservationRepository repository = new ReservationRepository();
    private final EventCatalogClient catalogClient = mock(EventCatalogClient.class);
    private final MutableClock clock = new MutableClock(START);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    private ReservationService service;

    @BeforeEach
    void setUp() {
        ReservationMetrics metrics = new ReservationMetrics(registry, repository);
        service = new ReservationService(repository, catalogClient, clock, HOLD_DURATION, metrics);

        when(catalogClient.findEvent(EVENT_ID))
                .thenReturn(Optional.of(new CatalogEvent(EVENT_ID, 100)));
    }

    @Test
    void holdsAFreeSeatUntilTheEndOfTheHoldDuration() {
        Reservation reservation = service.hold(EVENT_ID, 10);

        assertThat(reservation.status()).isEqualTo(ReservationStatus.HELD);
        assertThat(reservation.expiresAt()).isEqualTo(START.plus(HOLD_DURATION));
        assertThat(attempts("held")).isEqualTo(1);
    }

    @Test
    void rejectsASeatThatIsAlreadyHeld() {
        service.hold(EVENT_ID, 10);

        assertThatThrownBy(() -> service.hold(EVENT_ID, 10))
                .isInstanceOf(SeatUnavailableException.class);
        assertThat(attempts("seat_unavailable")).isEqualTo(1);
    }

    @Test
    void rejectsAnUnknownEvent() {
        when(catalogClient.findEvent("evt-999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.hold("evt-999", 10))
                .isInstanceOf(EventNotFoundException.class);
        assertThat(attempts("event_not_found")).isEqualTo(1);
    }

    @Test
    void rejectsASeatBeyondTheEventCapacity() {
        assertThatThrownBy(() -> service.hold(EVENT_ID, 101))
                .isInstanceOf(InvalidSeatException.class);
        assertThat(attempts("invalid_seat")).isEqualTo(1);
    }

    @Test
    void reportsCatalogUnavailabilityWithoutHoldingTheSeat() {
        when(catalogClient.findEvent(EVENT_ID))
                .thenThrow(new CatalogUnavailableException(new RuntimeException("connection refused")));

        assertThatThrownBy(() -> service.hold(EVENT_ID, 10))
                .isInstanceOf(CatalogUnavailableException.class);
        assertThat(attempts("catalog_unavailable")).isEqualTo(1);
        assertThat(repository.countHeld()).isZero();
    }

    @Test
    void confirmsAHeldReservation() {
        Reservation held = service.hold(EVENT_ID, 10);

        Reservation confirmed = service.confirm(held.id());

        assertThat(confirmed.status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(counter("booking.reservations.confirmed")).isEqualTo(1);
    }

    @Test
    void confirmingTwiceIsIdempotentAndCountedOnce() {
        Reservation held = service.hold(EVENT_ID, 10);

        Reservation first = service.confirm(held.id());
        Reservation second = service.confirm(held.id());

        assertThat(second).isEqualTo(first);
        assertThat(counter("booking.reservations.confirmed")).isEqualTo(1);
    }

    @Test
    void confirmsOneSecondBeforeTheHoldExpires() {
        Reservation held = service.hold(EVENT_ID, 10);
        clock.advance(HOLD_DURATION.minusSeconds(1));

        assertThat(service.confirm(held.id()).status()).isEqualTo(ReservationStatus.CONFIRMED);
    }

    @Test
    void rejectsConfirmationOnceTheHoldHasExpiredAndReleasesTheSeat() {
        Reservation held = service.hold(EVENT_ID, 10);
        clock.advance(HOLD_DURATION);

        assertThatThrownBy(() -> service.confirm(held.id()))
                .isInstanceOf(ReservationExpiredException.class);
        assertThat(service.get(held.id()).status()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(counter("booking.reservations.expired")).isEqualTo(1);
        assertThat(service.hold(EVENT_ID, 10).status()).isEqualTo(ReservationStatus.HELD);
    }

    @Test
    void rejectsConfirmationOfAnUnknownReservation() {
        assertThatThrownBy(() -> service.confirm("unknown"))
                .isInstanceOf(ReservationNotFoundException.class);
    }

    @Test
    void confirmingAReservationAlreadyExpiredByTheTaskDoesNotCountItTwice() {
        Reservation held = service.hold(EVENT_ID, 10);
        clock.advance(HOLD_DURATION);
        service.expireOverdueHolds();

        assertThatThrownBy(() -> service.confirm(held.id()))
                .isInstanceOf(ReservationExpiredException.class);
        assertThat(counter("booking.reservations.expired")).isEqualTo(1);
    }

    @Test
    void expiresOverdueHoldsAndReleasesTheirSeats() {
        Reservation first = service.hold(EVENT_ID, 10);
        Reservation second = service.hold(EVENT_ID, 11);
        clock.advance(HOLD_DURATION.plusMinutes(1));

        int expired = service.expireOverdueHolds();

        assertThat(expired).isEqualTo(2);
        assertThat(service.get(first.id()).status()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(service.get(second.id()).status()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(counter("booking.reservations.expired")).isEqualTo(2);
        assertThat(heldGauge()).isZero();
        assertThat(service.hold(EVENT_ID, 10).status()).isEqualTo(ReservationStatus.HELD);
    }

    @Test
    void doesNotExpireHoldsThatAreStillWithinTheirTime() {
        service.hold(EVENT_ID, 10);
        clock.advance(HOLD_DURATION.minusSeconds(1));

        assertThat(service.expireOverdueHolds()).isZero();
        assertThat(heldGauge()).isEqualTo(1);
    }

    @Test
    void doesNotExpireConfirmedReservations() {
        Reservation held = service.hold(EVENT_ID, 10);
        service.confirm(held.id());
        clock.advance(HOLD_DURATION.plusMinutes(1));

        assertThat(service.expireOverdueHolds()).isZero();
        assertThat(service.get(held.id()).status()).isEqualTo(ReservationStatus.CONFIRMED);
    }

    @Test
    void rejectsLookupOfAnUnknownReservation() {
        assertThatThrownBy(() -> service.get("unknown"))
                .isInstanceOf(ReservationNotFoundException.class);
    }

    private double attempts(String outcome) {
        return registry.get("booking.reservations").tag("outcome", outcome).counter().count();
    }

    private double counter(String name) {
        return registry.get(name).counter().count();
    }

    private double heldGauge() {
        return registry.get("booking.reservations.held").gauge().value();
    }
}