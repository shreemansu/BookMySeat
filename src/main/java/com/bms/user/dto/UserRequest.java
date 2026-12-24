package com.bms.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record UserRequest(
        @Email(message = "Enter valid email")
        @NotBlank(message = "Email can't be blank")
        String email,
        @NotBlank(message = "Full name can't be blank")
        String fullName
) {
}
