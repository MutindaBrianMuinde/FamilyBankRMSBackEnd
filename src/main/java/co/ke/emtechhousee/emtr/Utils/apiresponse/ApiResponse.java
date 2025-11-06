package com.curlstack.storems.utils.apiresponse.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiResponse<T> {
    private boolean success;
    private T result;
    private int code;
    private String message;
    private String timestamp;
    private String traceId;
}
