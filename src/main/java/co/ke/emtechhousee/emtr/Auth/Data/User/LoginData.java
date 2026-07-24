package co.ke.emtechhousee.emtr.Auth.Data.User;

import lombok.*;

import java.io.Serializable;
import java.util.List;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class LoginData implements Serializable {
    @Builder.Default
    private Long id = null;

    @Builder.Default
    private Boolean hasAcceptedTerms = false;

    @Builder.Default
    private String email = null;

    @Builder.Default
    private Integer firstLogin = null;

    @Builder.Default
    private String firstName = null;

    @Builder.Default
    private String lastName = null;

    @Builder.Default
    private UserRoleData roles = null;
//
//    @Builder.Default
//    private String token = null;
//
//    @Builder.Default
//    private String refreshToken = null;
}
