package com.eventora.event;

import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.List;

import static com.eventora.event.TicketModels.*;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final TicketService service;

    public BookingController(TicketService service) {
        this.service = service;
    }

    @GetMapping("/me")
    public List<BookingData> myBookings(Principal principal) {
        return service.myBookings(principal.getName());
    }

    @PostMapping("/{id}/cancel")
    public BookingData cancel(
            @PathVariable long id,
            Principal principal) {

        return service.cancel(id, principal.getName());
    }
}