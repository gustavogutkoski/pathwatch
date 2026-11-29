package com.encoretickets.booking.reservation.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.encoretickets.booking.catalog.CatalogUnavailableException;
import com.encoretickets.booking.reservation.Reservation;
import com.encoretickets.booking.reservation.ReservationService;
import com.encoretickets.booking.reservation.ReservationStatus;
import com.encoretickets.booking.reservation.exception.EventNotFoundException;
import com.encoretickets.booking.reservation.exception.InvalidSeatException;
import com.encoretickets.booking.reservation.exception.ReservationExpiredException;
import com.encoretickets.booking.reservation.exception.ReservationNotFoundException;
import com.encoretickets.booking.reservation.exception.SeatUnavailableException;

@WebMvcTest(ReservationController.class)
class ReservationControllerTest {

    private static final Instant EXPIRES_AT = Instant.parse("2026-01-01T10:02:00Z");
    private static final Reservation HELD =
            new Reservation("res-1", "evt-001", 10, ReservationStatus.HELD, EXPIRES_AT);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReservationService service;

    @Test
    void createsAReservationAndPointsToIt() throws Exception {
        when(service.hold("evt-001", 10)).thenReturn(HELD);

        mockMvc.perform(post("/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":"evt-001","seatNumber":10}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/reservations/res-1")))
                .andExpect(jsonPath("$.id").value("res-1"))
                .andExpect(jsonPath("$.status").value("HELD"));
    }

    @Test
    void rejectsAnInvalidRequestWithoutCallingTheService() throws Exception {
        mockMvc.perform(post("/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":"","seatNumber":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        verifyNoInteractions(service);
    }

    @Test
    void returnsConflictWhenTheSeatIsTaken() throws Exception {
        when(service.hold("evt-001", 10)).thenThrow(new SeatUnavailableException("evt-001", 10));

        mockMvc.perform(post("/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":"evt-001","seatNumber":10}
                                """))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("https://encoretickets.example/problems/seat-unavailable"))
                .andExpect(jsonPath("$.title").value("Seat unavailable"))
                .andExpect(jsonPath("$.eventId").value("evt-001"))
                .andExpect(jsonPath("$.seatNumber").value(10));
    }

    @Test
    void returnsNotFoundForAnUnknownEvent() throws Exception {
        when(service.hold("evt-999", 10)).thenThrow(new EventNotFoundException("evt-999"));

        mockMvc.perform(post("/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":"evt-999","seatNumber":10}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Event not found"))
                .andExpect(jsonPath("$.eventId").value("evt-999"));
    }

    @Test
    void returnsBadRequestForASeatOutsideTheEvent() throws Exception {
        when(service.hold("evt-001", 500)).thenThrow(new InvalidSeatException("evt-001", 500, 100));

        mockMvc.perform(post("/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":"evt-001","seatNumber":500}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid seat"))
                .andExpect(jsonPath("$.totalSeats").value(100));
    }

    @Test
    void returnsServiceUnavailableWithoutExposingTheCatalog() throws Exception {
        when(service.hold("evt-001", 10))
                .thenThrow(new CatalogUnavailableException(new RuntimeException("connection refused")));

        mockMvc.perform(post("/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":"evt-001","seatNumber":10}
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("Reservations are temporarily unavailable"))
                .andExpect(content().string(not(containsString("catalog"))));
    }

    @Test
    void neverLeaksInternalDetailsOnUnexpectedErrors() throws Exception {
        when(service.hold("evt-001", 10))
                .thenThrow(new IllegalStateException("db password is hunter2"));

        mockMvc.perform(post("/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventId":"evt-001","seatNumber":10}
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred"))
                .andExpect(content().string(not(containsString("hunter2"))));
    }

    @Test
    void returnsNotFoundForAnUnknownReservation() throws Exception {
        when(service.get("unknown")).thenThrow(new ReservationNotFoundException("unknown"));

        mockMvc.perform(get("/reservations/unknown"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.reservationId").value("unknown"));
    }

    @Test
    void returnsAnExistingReservation() throws Exception {
        when(service.get("res-1")).thenReturn(HELD);

        mockMvc.perform(get("/reservations/res-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("res-1"))
                .andExpect(jsonPath("$.status").value("HELD"));
    }

    @Test
    void confirmsAReservation() throws Exception {
        when(service.confirm("res-1")).thenReturn(HELD.withStatus(ReservationStatus.CONFIRMED));

        mockMvc.perform(post("/reservations/res-1/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    void returnsConflictWhenConfirmingAnExpiredReservation() throws Exception {
        when(service.confirm("res-1")).thenThrow(new ReservationExpiredException("res-1"));

        mockMvc.perform(post("/reservations/res-1/confirm"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://encoretickets.example/problems/reservation-expired"));
    }
}