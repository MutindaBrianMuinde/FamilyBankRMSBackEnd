package co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs.ColumnRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs.ColumnResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Models.Column;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Repository.ColumnRepository;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

@Service
@RequiredArgsConstructor
@Slf4j
public class ColumnService {

    private final ColumnRepository columnRepository;

    @Transactional
    public ColumnResponse createColumn(ColumnRequest request, String createdBy) {
        log.info("Creating column: {}", request.getColumnName());

        if (columnRepository.existsByColumnName(request.getColumnName())) {
            throw new ApiException(HttpStatus.CONFLICT, "Column already exists", "COLUMN_EXISTS");
        }

        Column column = Column.builder()
                .columnName(request.getColumnName())
                .headerName(request.getHeaderName())
                .dataType(request.getDataType())
                .status(request.getStatus() != null ? request.getStatus() : true)
                .createdBy(createdBy)
                .build();

        Column saved = columnRepository.save(column);
        return mapToResponse(saved);
    }

    @Transactional
    public ColumnResponse updateColumn(Long id, ColumnRequest request, String updatedBy) {
        log.info("Updating column with id: {}", id);

        Column column = columnRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Column not found", "COLUMN_NOT_FOUND"));

        if (!column.getColumnName().equals(request.getColumnName()) &&
                columnRepository.existsByColumnName(request.getColumnName())) {
            throw new ApiException(HttpStatus.CONFLICT, "Column name already exists", "COLUMN_EXISTS");
        }

        column.setColumnName(request.getColumnName());
        column.setHeaderName(request.getHeaderName());
        column.setDataType(request.getDataType());
        if (request.getStatus() != null) {
            column.setStatus(request.getStatus());
        }
        column.setUpdatedBy(updatedBy);

        Column updated = columnRepository.save(column);
        return mapToResponse(updated);
    }

    @Transactional(readOnly = true)
    public Page<ColumnResponse> getAllColumns(Pageable pageable) {
        log.info("Fetching all columns");

        return columnRepository.findAll(pageable)
                .map(this::mapToResponse);
    }

    @Transactional
    public void deleteColumn(Long id, String deletedBy) {
        log.info("Soft deleting column with id: {}", id);

        Column column = columnRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Column not found", "COLUMN_NOT_FOUND"));

        column.setDeletedBy(deletedBy);
        columnRepository.delete(column);
    }

    private ColumnResponse mapToResponse(Column column) {
        return ColumnResponse.builder()
                .id(column.getId())
                .columnName(column.getColumnName())
                .headerName(column.getHeaderName())
                .dataType(column.getDataType())
                .status(column.getStatus())
                .createdAt(column.getCreatedAt())
                .updatedAt(column.getUpdatedAt())
                .createdBy(column.getCreatedBy())
                .updatedBy(column.getUpdatedBy())
                .build();
    }
}