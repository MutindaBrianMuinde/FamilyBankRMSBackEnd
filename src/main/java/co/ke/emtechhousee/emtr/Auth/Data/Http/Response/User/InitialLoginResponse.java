package co.ke.emtechhousee.emtr.Auth.Data.Http.Response.User;

import lombok.*;
import org.springframework.http.HttpStatus;

import java.io.Serializable;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class InitialLoginResponse implements Serializable {
    @Builder.Default
    private Integer status = HttpStatus.NOT_FOUND.value();

    @Builder.Default
    private String message = HttpStatus.NOT_FOUND.getReasonPhrase();

    @Builder.Default
    private String token = null;

    private String iat;

    private String expat;

    @Builder.Default
    private Boolean hasAcceptedTerms =false;
}
