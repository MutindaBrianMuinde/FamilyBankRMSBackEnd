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


    private LocalDateTime createdAd;
    private LocalDateTime updatedAt;


    @Column(name = "imap_host")
    private String imapHost;

    @Column(name = "imap_port")
    private Integer imapPort;

    @Column(name = "imap_username")
    private String imapUsername;

    @Column(name = "imap_password")
    private String imapPassword;

    @Column(name = "use_imap")
    private Boolean useImap = false;

    @PrePersist
    public void prePersist() {
        this.createdAd = LocalDateTime.now();
    }

}
