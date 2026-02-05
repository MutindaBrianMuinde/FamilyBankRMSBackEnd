package co.ke.emtechhousee.emtr.Utils.Httum.Model;


import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@ToString(exclude = "glEntryConfig")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "narration_config")
public class NarrationConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_entry_config_id", nullable = false, foreignKey = @ForeignKey(name = "fk_narration_gl_entry"))
    private GlEntryConfig glEntryConfig;

    @Column(name = "custom_text", length = 500)
    private String customText; // Custom text to add to narration

    @Column(name = "column_name", length = 100)
    private String columnName; // Column to use for dynamic narration

    @Enumerated(EnumType.STRING)
    @Column(name = "text_position", nullable = false)
    private TextPosition textPosition = TextPosition.BEGINNING; // Where to place custom text

    @Column(name = "text_separator", length = 10)
    private String separator = " - ";

    @Column(name = "use_column", nullable = false)
    private Boolean useColumn = false; // Whether to include column value

    @Column(name = "use_custom_text", nullable = false)
    private Boolean useCustomText = false; // Whether to include custom text

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public enum TextPosition {
        BEGINNING,  // Custom text before column value
        END         // Custom text after column value
    }

    /**
     * Build the complete narration based on configuration
     * @param columnValue The value from the specified column
     * @return The complete narration string
     */
    public String buildNarration(String columnValue) {
        if (!useCustomText && !useColumn) {
            return "";
        }

        if (useCustomText && !useColumn) {
            return customText != null ? customText : "";
        }

        if (!useCustomText && useColumn) {
            return columnValue != null ? columnValue : "";
        }

        // Both custom text and column are used
        String text = customText != null ? customText : "";
        String value = columnValue != null ? columnValue : "";
        String sep = separator != null ? separator : " ";

        if (textPosition == TextPosition.BEGINNING) {
            return text + sep + value;
        } else {
            return value + sep + text;
        }
    }

    // Validation
    @PrePersist
    @PreUpdate
    private void validate() {
        if (useCustomText && (customText == null || customText.trim().isEmpty())) {
            throw new IllegalStateException("Custom text is required when useCustomText is true");
        }
        if (useColumn && (columnName == null || columnName.trim().isEmpty())) {
            throw new IllegalStateException("Column name is required when useColumn is true");
        }
        if (!useCustomText && !useColumn) {
            throw new IllegalStateException("At least one of useCustomText or useColumn must be true");
        }
    }
}


