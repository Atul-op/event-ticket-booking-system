package com.eventora.event;

import com.eventora.security.JwtService;
import com.eventora.user.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

import java.time.OffsetDateTime;
import java.util.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
class TicketApiTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired JwtService jwt;

    String admin;
    String user;
    String otherUser;

    @BeforeEach
    void setup() {
        admin = token(Role.ADMIN);
        user = token(Role.USER);
        otherUser = token(Role.USER);
    }

    private String token(Role role) {
        UserAccount account = users.saveAndFlush(
                new UserAccount(
                        "Test User",
                        UUID.randomUUID() + "@example.com",
                        encoder.encode("Password123"),
                        role
                )
        );
        return jwt.generateToken(account);
    }

    private ResultActions call(
            MockHttpServletRequestBuilder request,
            String token,
            Object body
    ) throws Exception {

        if (token != null)
            request.header("Authorization", "Bearer " + token);

        if (body != null)
            request.contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(body));

        return mvc.perform(request);
    }

    private Map<String, Object> event(String code, int seats) {
        return Map.of(
                "eventCode", code,
                "name", "Music Festival",
                "venue", "Indore",
                "category", "Concert",
                "dateTime", OffsetDateTime.now().plusDays(5).toString(),
                "ticketPrice", 500,
                "availableSeats", seats
        );
    }

    private long id(ResultActions result) throws Exception {
        return json.readTree(result.andReturn()
                        .getResponse().getContentAsString())
                .get("id").asLong();
    }

    private long createEvent(int seats) throws Exception {
        return id(call(post("/api/events"), admin,
                event(UUID.randomUUID().toString(), seats))
                .andExpect(status().isCreated()));
    }

    private String eventUrl(long id) {
        return "/api/events/" + id;
    }

    @Test
    void shouldRejectUnauthenticatedRequests() throws Exception {
        call(get("/api/events"), null, null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRejectInvalidToken() throws Exception {
        call(get("/api/events"), "invalid-token", null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRestrictEventManagementToAdmin() throws Exception {
        call(post("/api/events"), user, event("TEST", 10))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldRejectDuplicateEventCodes() throws Exception {
        String code = UUID.randomUUID().toString();

        call(post("/api/events"), admin, event(code, 10))
                .andExpect(status().isCreated());

        call(post("/api/events"), admin, event(code, 10))
                .andExpect(status().isConflict());
    }

    @Test
    void shouldSearchEvents() throws Exception {
        createEvent(10);

        call(get("/api/events/search")
                        .param("name", "Music")
                        .param("venue", "Indore")
                        .param("category", "Concert")
                        .param("minPrice", "400")
                        .param("maxPrice", "600"),
                user, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name")
                        .value("Music Festival"));
    }

    @Test
    void shouldBookTicketsAndCalculateTotalPrice() throws Exception {
        long eventId = createEvent(5);

        call(post(eventUrl(eventId) + "/book"),
                user, Map.of("tickets", 2))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tickets").value(2))
                .andExpect(jsonPath("$.totalPrice").value(1000))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        call(get("/api/bookings/me"), user, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tickets").value(2));

        call(post(eventUrl(eventId) + "/book"),
                user, Map.of("tickets", 4))
                .andExpect(status().isConflict());
    }

    @Test
    void shouldRejectInvalidTicketQuantities() throws Exception {
        long eventId = createEvent(5);

        for (Number quantity : List.of(0, -1, 1.5)) {
            call(post(eventUrl(eventId) + "/book"),
                    user, Map.of("tickets", quantity))
                    .andExpect(status().isBadRequest());
        }

        // All five seats should remain available.
        call(post(eventUrl(eventId) + "/book"),
                user, Map.of("tickets", 5))
                .andExpect(status().isCreated());
    }

    @Test
    void shouldRejectBookingPastEvents() throws Exception {
        Map<String, Object> body = new HashMap<>(
                event(UUID.randomUUID().toString(), 10));

        body.put("dateTime",
                OffsetDateTime.now().minusDays(1).toString());

        long id = id(call(post("/api/events"), admin, body)
                .andExpect(status().isCreated()));

        call(post(eventUrl(id) + "/book"),
                user, Map.of("tickets", 1))
                .andExpect(status().isConflict());
    }

    @Test
    void shouldCancelBookingOnlyOnceAndRestoreSeats()
            throws Exception {

        long eventId = createEvent(2);

        long bookingId = id(call(
                post(eventUrl(eventId) + "/book"),
                user, Map.of("tickets", 2))
                .andExpect(status().isCreated()));

        String cancel = "/api/bookings/" + bookingId + "/cancel";

        call(post(cancel), otherUser, null)
                .andExpect(status().isForbidden());

        call(post(cancel), user, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        call(post(cancel), user, null)
                .andExpect(status().isConflict());

        call(post(eventUrl(eventId) + "/book"),
                user, Map.of("tickets", 2))
                .andExpect(status().isCreated());
    }

    @Test
    void shouldAllowOnlyAdminToAddSeats() throws Exception {
        long eventId = createEvent(0);
        String url = eventUrl(eventId) + "/add-seats";

        call(post(url), user, Map.of("seats", 5))
                .andExpect(status().isForbidden());

        call(post(url), admin, Map.of("seats", 5))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableSeats").value(5));
    }

    @Test
    void shouldUpdateAndDeleteEvents() throws Exception {
        long eventId = createEvent(5);

        Map<String, Object> body = new HashMap<>(
                event(UUID.randomUUID().toString(), 5));

        body.put("name", "Updated Festival");

        call(put(eventUrl(eventId)), admin, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name")
                        .value("Updated Festival"));

        call(delete(eventUrl(eventId)), admin, null)
                .andExpect(status().isNoContent());

        call(post(eventUrl(eventId) + "/book"),
                user, Map.of("tickets", 1))
                .andExpect(status().isNotFound());
    }
}