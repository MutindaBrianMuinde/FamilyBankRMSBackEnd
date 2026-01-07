package co.ke.emtechhousee.emtr.Utils.mailutil;

import com.google.api.client.auth.oauth2.Credential;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table
@Builder
public class MailConfigEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String email;

    private String securityJsonLocation;

    private Integer downloadInterval;

    @ElementCollection
    private List<String> fileNames;

    private String downloadDir;

    @Column(columnDefinition = "TEXT")
    private String credentialJson;
    @ElementCollection
    private List<String> scopes;

    private String tokensDir;


    private LocalDateTime createdAd;
    private LocalDateTime updatedAt;

    @PrePersist
    public void prePersist() {
        this.createdAd = LocalDateTime.now();
    }

}
