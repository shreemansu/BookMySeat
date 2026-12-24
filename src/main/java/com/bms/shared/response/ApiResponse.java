package com.bms.shared.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatus;

import java.time.Instant;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ApiResponse <T>{
    private String serviceName;
    private boolean success;
    private String type;
    private int statusCode;
    private T payload;
    private Instant timeStamp;

    public static<T> ApiResponse<T> success(HttpStatus httpStatus, T payload){
        return ApiResponse.<T>builder()
                .serviceName("BookMySeat")
                .success(true)
                .type(payload!=null?payload.getClass().getSimpleName():"void")
                .statusCode(httpStatus.value())
                .payload(payload)
                .timeStamp(Instant.now())
                .build();
    }
    public static<T> ApiResponse<T> failed(HttpStatus httpStatus, T payload){
        return ApiResponse.<T>builder()
                .serviceName("BookMySeat")
                .success(false)
                .type(payload!=null?payload.getClass().getSimpleName():"void")
                .statusCode(httpStatus.value())
                .payload(payload)
                .timeStamp(Instant.now())
                .build();
    }
}
