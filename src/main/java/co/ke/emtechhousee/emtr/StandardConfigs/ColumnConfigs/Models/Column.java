package co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Models;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.Where;

import java.time.LocalDateTime;

@Entity
@Table(name = "columns")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@SQLDelete(sql = "UPDATE columns SET deleted_by = 'SYSTEM' WHERE id = ?")
@Where(clause = "deleted_by IS NULL")
public class Column {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @jakarta.persistence.Column(name = "column_name", nullable = false, unique = true, length = 255)
    private String columnName;

    @jakarta.persistence.Column(name = "header_name", length = 255)
    private String headerName;

    @jakarta.persistence.Column(name = "data_type", length = 50)
    private String dataType;

    @jakarta.persistence.Column(name = "status", nullable = false)
    private Boolean status = true;

    @jakarta.persistence.Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @jakarta.persistence.Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @jakarta.persistence.Column(name = "created_by", nullable = false, updatable = false, length = 255)
    private String createdBy;

    @jakarta.persistence.Column(name = "updated_by", length = 255)
    private String updatedBy;

    @jakarta.persistence.Column(name = "deleted_by", length = 255)
    private String deletedBy;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}