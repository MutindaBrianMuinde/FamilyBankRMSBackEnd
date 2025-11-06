package com.curlstack.storems.utils.apiresponse.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class PagedResponse<T> {
    private List<T> data;
    private int currentPage;
    private long totalItems;
    private int totalPages;
}
