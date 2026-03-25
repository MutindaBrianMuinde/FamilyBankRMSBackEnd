package co.ke.emtechhousee.emtr.Utils.apiresponse;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public class ResponseBuilder {
    public static <T> ApiResponse<T> success(T result, String message) {
        return ApiResponse.<T>builder()
                .success(true)
                .code(HttpStatus.OK.value())
                .message(message)
                .timestamp(OffsetDateTime.now().toString())
                .result(result)
                .build();
    }

    public static <T> ApiResponse<PagedResponse<T>> paged(List<T> data, int currentPage, long totalItems, int totalPages, String message) {
        PagedResponse<T> paged = PagedResponse.<T>builder()
                .data(data)
                .currentPage(currentPage)
                .totalItems(totalItems)
                .totalPages(totalPages)
                .build();

        return success(paged, message);
    }
    /**
     * NEW METHOD (supports Spring Page)
     */
    public static <T> ApiResponse<PagedResponse<T>> paged(Page<T> page) {

        boolean empty = page.getContent() == null || page.getContent().isEmpty();

        String message = empty
                ? "No records found"
                : "Records fetched successfully";

        PagedResponse<T> paged = PagedResponse.<T>builder()
                .data(page.getContent())
                .currentPage(page.getNumber())
                .pageSize(page.getSize())
                .totalItems(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .hasNext(page.hasNext())
                .hasPrevious(page.hasPrevious())
                .build();

        return success(paged, message);
    }


    public static ApiResponse<?> failure(String message, HttpStatus status) {
        return ApiResponse.builder()
                .success(false)
                .code(status.value())
                .message(message)
                .timestamp(OffsetDateTime.now().toString())
                .build();
    }
}
