package co.ke.emtechhousee.emtr.notificationengine;
import co.ke.emtechhousee.emtr.notificationengine.enums.ActionTypes;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Builder
public class NotificationEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(updatable = false)
    private LocalDateTime notificationTime;
    private Long moduleId;
    //
//    @Column(columnDefinition = "TEXT")
//    @Lob
//    private String notificationMessage;  // I dont save the message since it is just a repetion of my template I save other things
    private String entityId;

    private String entityName;

    private String initiatedBy;

    private String outcome;
    //    @Enumerated(EnumType.STRING)
//    @Column(columnDefinition = "VARCHAR(150)")
//    private RequiredAction requiredAction;
//
//    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "VARCHAR(150)")
    private String navigation;
    @Enumerated(EnumType.STRING)
    @Column(columnDefinition = "VARCHAR(150)")
    private NotificationType notificationType;
    private String permission;

    private String actionType;
    @Transient
    private boolean readByThisUser;
    @PrePersist
    public void prePersist() {
        this.notificationTime = LocalDateTime.now();
    }
}