package com.eventora.event;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

public final class TicketModels {

    private TicketModels() {}

    public record EventRequest(
            @NotBlank @Size(max = 64)
            String eventCode,

            @NotBlank @Size(max = 150)
            String name,

            @NotBlank @Size(max = 200)
            String venue,

            @NotBlank @Size(max = 80)
            String category,

            @NotNull
            OffsetDateTime dateTime,

            @NotNull @DecimalMin("0.00")
            @Digits(integer = 10, fraction = 2)
            BigDecimal ticketPrice,

            @PositiveOrZero
            Integer availableSeats
    ) {}

    public record EventData(
            Long id,
            String eventCode,
            String name,
            String venue,
            String category,
            OffsetDateTime dateTime,
            BigDecimal ticketPrice,
            int availableSeats
    ) {}

    public record BookingData(
            Long id,
            Long eventId,
            String eventName,
            String eventVenue,
            OffsetDateTime eventDateTime,
            int tickets,
            BigDecimal totalPrice,
            OffsetDateTime bookedAt,
            String status
    ) {}
}