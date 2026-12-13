package com.eventora.event;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.OffsetDateTime;
import java.util.List;

import static com.eventora.event.TicketModels.*;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final TicketService service;

    public EventController(TicketService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EventData create(@Valid @RequestBody EventRequest request) {
        return service.create(request);
    }

    @GetMapping
    public List<EventData> upcoming() {
        return service.search(null, null, null,
                null, null, null, null);
    }

    @GetMapping("/search")
    public List<EventData> search(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String venue,
            @RequestParam(required = false) String category,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
            OffsetDateTime startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
            OffsetDateTime endDate,

            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice) {

        return service.search(name, venue, category,
                startDate, endDate, minPrice, maxPrice);
    }

    @PutMapping("/{id}")
    public EventData update(
            @PathVariable long id,
            @Valid @RequestBody EventRequest request) {

        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        service.delete(id);
    }

    @PostMapping("/{id}/book")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingData book(
            @PathVariable long id,
            @RequestBody JsonNode request,
            Principal principal) {

        return service.book(
                id, quantity(request, "tickets"), principal.getName());
    }

    @PostMapping("/{id}/add-seats")
    public EventData addSeats(
            @PathVariable long id,
            @RequestBody JsonNode request) {

        return service.addSeats(id, quantity(request, "seats"));
    }

    private int quantity(JsonNode request, String field) {

        JsonNode value = request.path(field);

        if (!value.isIntegralNumber()
                || !value.canConvertToInt()
                || value.asInt() < 1) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    field + " must be a positive whole number");
        }

        return value.asInt();
    }
}