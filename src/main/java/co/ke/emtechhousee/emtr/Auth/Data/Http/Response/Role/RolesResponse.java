package co.ke.emtechhousee.emtr.Auth.Data.Http.Response.Role;

import co.ke.emtechhousee.emtr.Auth.Data.Role.RoleData;
import lombok.*;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;

import java.io.Serializable;
import java.util.List;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class RolesResponse implements Serializable {
    @Builder.Default
    private Integer status = HttpStatus.NOT_FOUND.value();

    @Builder.Default
    private String message = HttpStatus.NOT_FOUND.getReasonPhrase();

    @Builder.Default
    private Page<RoleData> roles = null;
}
