package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.BodyType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.AuthType;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.Where;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.*;

@Entity
@Table(name = "source_location")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@SQLDelete(sql = "UPDATE source_location SET deleted_by = 'SYSTEM' WHERE id = ?")
@Where(clause = "deleted_by IS NULL")

public class SourceLocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    private SourceType sourceType = SourceType.LOCAL;

    @Column(name = "local_path", columnDefinition = "TEXT")
    private String localPath;

    @Column(name = "remote_path", columnDefinition = "TEXT")
    private String remotePath;

    @Column(name = "hostname", length = 255)
    private String hostname;

    @Column(name = "port")
    private Integer port;

    @Column(name = "username", length = 255)
    private String username;

    @Column(name = "password", length = 255)
    private String password;

    @Column(name = "client_id", length = 255)
    private String clientId;

    @Column(name = "client_secret", length = 255)
    private String clientSecret;

    @Column(name = "api_key", length = 500)
    private String apiKey;

    @Column(name = "http_method", length = 500)
    private String httpMethod;

    @Column(name = "protocol", length = 255)
    private String protocol;

    @Column(name = "query", columnDefinition = "TEXT")
    private String query;
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private TargetType targetType = TargetType.FILE;

    @Builder.Default
    @Column(name = "status", nullable = false)
    private Boolean status = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "created_by", nullable = false, updatable = false, length = 255)
    private String createdBy;

    @Column(name = "updated_by", length = 255)
    private String updatedBy;

    @Column(name = "created_by_email", length = 255)
    private String createdByEmail;

    @Column(name = "updated_by_email", length = 255)
    private String updatedByEmail;

    @Column(name = "deleted_by", length = 255)
    private String deletedBy;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recon_file_config_id", nullable = false)
    private FileConfig reconFileConfig;

    @OneToMany(mappedBy = "sourceLocation", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonManagedReference
    @Builder.Default
    private List<ApiHeader> apiHeaders = new ArrayList<>();

    @OneToMany(mappedBy = "sourceLocation", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonManagedReference
    @Builder.Default
    private List<ApiAttribute> apiAttributes = new ArrayList<>();

    @ElementCollection
    private List<String> fileNames;

    @ElementCollection
    private List<String> fromEmails;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public void addApiHeader(ApiHeader header) {
        apiHeaders.add(header);
        header.setSourceLocation(this);
    }

    public void addApiAttribute(ApiAttribute attribute) {
        apiAttributes.add(attribute);
        attribute.setSourceLocation(this);
    }

    public String getHttpMethod() {
        if (this.query != null || (this.hostname != null && this.hostname.toLowerCase().contains("get"))) {
            return "GET";
        }
        boolean hasRequestBody = this.apiAttributes.stream()
                .anyMatch(attr -> "request_body".equalsIgnoreCase(String.valueOf(attr.getType())));

        if (hasRequestBody) {
            return "POST";
        }
        return "GET";
    }

    // New fields for multi-DB support
    @Column(name = "database_type", length = 50)
    private String databaseType; // ENUM: MYSQL, POSTGRESQL, ORACLE, SQLSERVER, MONGODB

    @Column(name = "database_name", length = 255)
    private String databaseName;

    @Column(name = "collection_name", length = 255)
    private String collectionName; // Required only for MongoDB
    @Builder.Default
    @Column(name = "auth_database", length = 255)
    private String authDatabase = "admin"; // MongoDB authentication database, usually "admin"

    @Column(name = "response_format", columnDefinition = "TEXT")
    private String responseFormat;

    @Column(name = "response_data_path")
    private String responseDataPath;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    private BodyType bodyType = BodyType.JSON;
    
    @Column(name = "token_path")
    private String tokenPath;
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private AuthType authType = AuthType.NONE;
    @Builder.Default
    @Column(name = "date_offset_days")
    private Integer dateOffsetDays = 0;

    @Builder.Default
    @Column(name = "rename_files_enabled", columnDefinition = "BOOLEAN DEFAULT FALSE")
    private Boolean renameFilesEnabled = false;

    @Builder.Default
    @Column(name = "post_rename_move_enabled", columnDefinition = "BOOLEAN DEFAULT FALSE")
    private Boolean postRenameMoveEnabled = false;

    @Column(name = "staging_path", columnDefinition = "TEXT")
    private String stagingPath;

    public enum TargetType {
        FILE,  
        FOLDER
    }


}