package co.ke.emtechhousee.emtr.Utils.apiresponse;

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

    public static ApiResponse<?> failure(String message, HttpStatus status) {
        return ApiResponse.builder()
                .success(false)
                .code(status.value())
                .message(message)
                .timestamp(OffsetDateTime.now().toString())
                .build();
    }
}
