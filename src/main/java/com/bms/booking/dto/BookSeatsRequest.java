package com.bms.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record BookSeatsRequest(
        @NotNull(message = "User id is required")
        Long userId,

        @NotNull(message = "Show id is required")
        Long showId,

        @NotEmpty(message = "At least one seat must be selected")
        @Size(max = 10, message = "Cannot book more than 10 seats at once")
        List<@NotBlank(message = "Seat number can't be blank") String> seatNumbers
) {}
