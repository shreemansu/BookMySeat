package com.bms.shows.service;

import com.bms.shows.dto.ShowRequest;
import com.bms.shows.dto.ShowSeatResponse;

import java.util.List;

public interface ShowService {

    String createShowService(ShowRequest request);

    List<ShowSeatResponse> getSeatsByShowId(Long showId);
}
