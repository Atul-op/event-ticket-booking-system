package com.eventora.event;

import com.eventora.user.UserRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;

import static com.eventora.event.TicketModels.*;

@Service
@Transactional
public class TicketService {

    private final JdbcTemplate jdbc;
    private final UserRepository users;

    public TicketService(JdbcTemplate jdbc, UserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    private static final RowMapper<EventData> EVENT = (rs, n) ->
            new EventData(
                    rs.getLong("id"),
                    rs.getString("event_code"),
                    rs.getString("name"),
                    rs.getString("venue"),
                    rs.getString("category"),
                    rs.getObject("event_datetime", OffsetDateTime.class),
                    rs.getBigDecimal("ticket_price"),
                    rs.getInt("available_seats")
            );

    private static final RowMapper<BookingData> BOOKING = (rs, n) ->
            new BookingData(
                    rs.getLong("id"),
                    rs.getLong("event_id"),
                    rs.getString("event_name"),
                    rs.getString("event_venue"),
                    rs.getObject("event_datetime", OffsetDateTime.class),
                    rs.getInt("tickets"),
                    rs.getBigDecimal("total_price"),
                    rs.getObject("booked_at", OffsetDateTime.class),
                    rs.getString("status")
            );

    private static final String BOOKING_QUERY = """
            SELECT b.*, e.name AS event_name,
                   e.venue AS event_venue, e.event_datetime
            FROM bookings b JOIN events e ON b.event_id = e.id
            """;

    // Event management

    public EventData create(EventRequest r) {

        if (r.availableSeats() == null)
            throw error(HttpStatus.BAD_REQUEST, "Available seats required");

        try {
            return jdbc.queryForObject("""
                INSERT INTO events
                (event_code, name, venue, category, event_datetime,
                 ticket_price, available_seats)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                RETURNING *
                """, EVENT,
                    code(r.eventCode()), r.name().trim(),
                    r.venue().trim(), r.category().trim(),
                    r.dateTime(), r.ticketPrice(), r.availableSeats());

        } catch (DuplicateKeyException e) {
            throw error(HttpStatus.CONFLICT, "Event code already exists");
        }
    }

    public EventData update(long id, EventRequest r) {

        try {
            return jdbc.query("""
                UPDATE events SET event_code=?, name=?, venue=?,
                category=?, event_datetime=?, ticket_price=?
                WHERE id=? AND deleted=false
                RETURNING *
                """, EVENT,
                            code(r.eventCode()), r.name().trim(),
                            r.venue().trim(), r.category().trim(),
                            r.dateTime(), r.ticketPrice(), id)
                    .stream().findFirst()
                    .orElseThrow(() -> notFound("Event"));

        } catch (DuplicateKeyException e) {
            throw error(HttpStatus.CONFLICT, "Event code already exists");
        }
    }

    public void delete(long id) {

        int updated = jdbc.update("""
                UPDATE events SET deleted=true
                WHERE id=? AND deleted=false
                """, id);

        if (updated == 0)
            throw notFound("Event");
    }

    @Transactional(readOnly = true)
    public List<EventData> search(
            String name, String venue, String category,
            OffsetDateTime startDate, OffsetDateTime endDate,
            BigDecimal minPrice, BigDecimal maxPrice) {

        if ((minPrice != null && minPrice.signum() < 0)
                || (maxPrice != null && maxPrice.signum() < 0)
                || (minPrice != null && maxPrice != null
                && minPrice.compareTo(maxPrice) > 0))
            throw error(HttpStatus.BAD_REQUEST, "Invalid price range");

        if (startDate != null && endDate != null
                && startDate.isAfter(endDate))
            throw error(HttpStatus.BAD_REQUEST, "Invalid date range");

        StringBuilder sql = new StringBuilder("""
                SELECT * FROM events
                WHERE deleted=false AND event_datetime > ?
                """);

        List<Object> args = new ArrayList<>();
        args.add(OffsetDateTime.now());

        if (name != null && !name.isBlank()) {
            sql.append(" AND name ILIKE ?");
            args.add("%" + name.trim() + "%");
        }

        if (venue != null && !venue.isBlank()) {
            sql.append(" AND venue ILIKE ?");
            args.add("%" + venue.trim() + "%");
        }

        if (category != null && !category.isBlank()) {
            sql.append(" AND category ILIKE ?");
            args.add(category.trim());
        }

        if (startDate != null) {
            sql.append(" AND event_datetime >= ?");
            args.add(startDate);
        }

        if (endDate != null) {
            sql.append(" AND event_datetime <= ?");
            args.add(endDate);
        }

        if (minPrice != null) {
            sql.append(" AND ticket_price >= ?");
            args.add(minPrice);
        }

        if (maxPrice != null) {
            sql.append(" AND ticket_price <= ?");
            args.add(maxPrice);
        }

        sql.append(" ORDER BY event_datetime, id");

        return jdbc.query(sql.toString(), EVENT, args.toArray());
    }

    // Booking management

    public BookingData book(long eventId, int tickets, String email) {

        requirePositive(tickets);

        long userId = userId(email);

        // Locks the event until the transaction completes.
        EventData event = lockEvent(eventId, false);

        if (!event.dateTime().isAfter(OffsetDateTime.now()))
            throw error(HttpStatus.CONFLICT, "Event has already started");

        if (tickets > event.availableSeats())
            throw error(HttpStatus.CONFLICT, "Insufficient available seats");

        BigDecimal totalPrice = event.ticketPrice()
                .multiply(BigDecimal.valueOf(tickets));

        jdbc.update("""
                UPDATE events
                SET available_seats=available_seats-?
                WHERE id=?
                """, tickets, eventId);

        Long bookingId = jdbc.queryForObject("""
                INSERT INTO bookings
                (user_id, event_id, tickets, total_price)
                VALUES (?, ?, ?, ?)
                RETURNING id
                """, Long.class, userId, eventId, tickets, totalPrice);

        return bookingById(bookingId);
    }

    public EventData addSeats(long eventId, int seats) {

        requirePositive(seats);

        EventData event = lockEvent(eventId, false);

        if ((long) event.availableSeats() + seats > Integer.MAX_VALUE)
            throw error(HttpStatus.BAD_REQUEST, "Seat limit exceeded");

        return jdbc.queryForObject("""
                UPDATE events SET available_seats=available_seats+?
                WHERE id=? RETURNING *
                """, EVENT, seats, eventId);
    }

    @Transactional(readOnly = true)
    public List<BookingData> myBookings(String email) {

        return jdbc.query(BOOKING_QUERY
                        + " WHERE b.user_id=? ORDER BY b.booked_at DESC",
                BOOKING, userId(email));
    }

    public BookingData cancel(long bookingId, String email) {

        long userId = userId(email);

        Map<String, Object> booking = jdbc.queryForList("""
                SELECT * FROM bookings WHERE id=? FOR UPDATE
                """, bookingId)
                .stream().findFirst()
                .orElseThrow(() -> notFound("Booking"));

        if (((Number) booking.get("user_id")).longValue() != userId)
            throw error(HttpStatus.FORBIDDEN, "Not your booking");

        if ("CANCELLED".equals(booking.get("status")))
            throw error(HttpStatus.CONFLICT, "Booking already cancelled");

        long eventId = ((Number) booking.get("event_id")).longValue();
        int tickets = ((Number) booking.get("tickets")).intValue();

        EventData event = lockEvent(eventId, true);

        if (!event.dateTime().isAfter(OffsetDateTime.now()))
            throw error(HttpStatus.CONFLICT, "Event has already started");

        if ((long) event.availableSeats() + tickets > Integer.MAX_VALUE)
            throw error(HttpStatus.CONFLICT, "Seat limit exceeded");

        jdbc.update("""
                UPDATE bookings SET status='CANCELLED' WHERE id=?
                """, bookingId);

        jdbc.update("""
                UPDATE events SET available_seats=available_seats+?
                WHERE id=?
                """, tickets, eventId);

        return bookingById(bookingId);
    }

    // Helpers

    private EventData lockEvent(long id, boolean includeDeleted) {

        String sql = "SELECT * FROM events WHERE id=?"
                + (includeDeleted ? "" : " AND deleted=false")
                + " FOR UPDATE";

        return jdbc.query(sql, EVENT, id)
                .stream().findFirst()
                .orElseThrow(() -> notFound("Event"));
    }

    private BookingData bookingById(long id) {
        return jdbc.queryForObject(
                BOOKING_QUERY + " WHERE b.id=?", BOOKING, id);
    }

    private long userId(String email) {
        return users.findByEmail(email)
                .orElseThrow(() -> error(
                        HttpStatus.UNAUTHORIZED, "User not found"))
                .getId();
    }

    private String code(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private void requirePositive(int count) {
        if (count < 1)
            throw error(HttpStatus.BAD_REQUEST,
                    "Quantity must be at least one");
    }

    private ResponseStatusException notFound(String resource) {
        return error(HttpStatus.NOT_FOUND, resource + " not found");
    }

    private ResponseStatusException error(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }
}