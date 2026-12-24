package com.bms.shows.controller;

import com.bms.shared.response.ApiResponse;
import com.bms.shows.dto.ShowRequest;
import com.bms.shows.dto.ShowSeatResponse;
import com.bms.shows.service.ShowService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v2/bms/show")
public class ShowController {

    private final ShowService showService;

    public ShowController(ShowService showService) {
        this.showService = showService;
    }

    @PostMapping("/create")
    public ResponseEntity<ApiResponse<String>> createShowWithSeatsController(@RequestBody @Valid ShowRequest request){
        String response=showService.createShowService(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(HttpStatus.CREATED,response));
    }

    @GetMapping("showSeats/{showId}")
    public ResponseEntity<ApiResponse<List<ShowSeatResponse>>> getShowSeatsByShowId(@PathVariable Long showId){
        List<ShowSeatResponse> response=showService.getSeatsByShowId(showId);
        return ResponseEntity.ok(ApiResponse.success(HttpStatus.OK,response));
    }
}
