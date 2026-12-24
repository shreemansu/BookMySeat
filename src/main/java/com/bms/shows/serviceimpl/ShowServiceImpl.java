package com.bms.shows.serviceimpl;

import com.bms.shared.exceptions.ResourceNotFoundException;
import com.bms.shows.dto.ShowRequest;
import com.bms.shows.enums.SeatStatus;
import com.bms.shows.model.ShowSeat;
import com.bms.shows.repository.ShowRepository;
import com.bms.shows.repository.ShowSeatRepository;
import com.bms.shows.dto.ShowSeatResponse;
import com.bms.shows.service.ShowService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;


@Service
public class ShowServiceImpl implements ShowService {

    private final ShowRepository showRepo;
    private final ShowSeatRepository showSeatRepo;

    public ShowServiceImpl(ShowRepository showRepo, ShowSeatRepository showSeatRepo) {
        this.showRepo = showRepo;
        this.showSeatRepo = showSeatRepo;
    }

    @Transactional
    @Override
    public String createShowService(ShowRequest request) {
        if(!request.endTime().isAfter(request.startTime())){
            throw new IllegalArgumentException("End time must be after start time");
        }
        Long showId= showRepo.createShow(request.movieName(),request.theatreName(),request.city(),request.screenName(),request.startTime(),request.endTime());

        List<ShowSeat> seats=buildSeats(showId,request.seatTiers());
        showSeatRepo.batchInsert(showId,seats);
        return "Show created with "+seats.size()+" seats having show id "+showId;
    }

    @Override
    public List<ShowSeatResponse> getSeatsByShowId(Long showId) {
        List<ShowSeat> seats=showSeatRepo.findByShowId(showId);
        if(seats.isEmpty()&& !showRepo.existsById(showId)){
            throw new ResourceNotFoundException("Show doesn't exists with id "+showId);
        }

        OffsetDateTime now=OffsetDateTime.now();
        return seats.stream()
                .map(seat -> toResponse(seat,now))
                .toList();
    }

    private ShowSeatResponse toResponse(ShowSeat seat,OffsetDateTime now){
        boolean expired=seat.seatStatus()==SeatStatus.LOCKED && seat.lockExpiresAt()!=null && seat.lockExpiresAt().isBefore(now);
        if(expired){
            return ShowSeatResponse.builder()
                    .seatNumber(seat.seatNumber())
                    .category(seat.seatCategory())
                    .status(SeatStatus.AVAILABLE)
                    .price(seat.price())
                    .lockedBy(null)
                    .lockExpiresAt(null)
                    .build();
        }
        return ShowSeatResponse.builder()
                .seatNumber(seat.seatNumber())
                .category(seat.seatCategory())
                .status(seat.seatStatus())
                .price(seat.price())
                .lockedBy(seat.lockedBy())
                .lockExpiresAt(seat.lockExpiresAt())
                .build();
    }

    private List<ShowSeat> buildSeats(Long showId,List<ShowRequest.SeatTierRequest> tierRequests){
        List<ShowSeat> seats=new ArrayList<>();
        for(ShowRequest.SeatTierRequest tier:tierRequests){
            for(int i=1;i<=tier.seatCount();i++){
                String seatNumber=tier.rowLabel().trim().toUpperCase()+i;
                seats.add(new ShowSeat(
                        null,
                        showId,
                        seatNumber,
                        tier.category(),
                        SeatStatus.AVAILABLE,
                        tier.price(),
                        null,
                        null
                ));
            }
        }
        return seats;
    }

}
