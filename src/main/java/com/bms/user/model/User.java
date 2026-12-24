package com.bms.user.model;

import lombok.Builder;

@Builder
public record User(
        Long id,
        String email,
        String fullName
) {
}
