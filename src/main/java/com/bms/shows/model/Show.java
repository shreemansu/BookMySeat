package com.bms.shows.model;

import java.time.OffsetDateTime;

public record Show(
        Long id,
        String movieName,
        String theatreName,
        String city,
        String screenName,
        OffsetDateTime startTime,
        OffsetDateTime endTime
) {
}
