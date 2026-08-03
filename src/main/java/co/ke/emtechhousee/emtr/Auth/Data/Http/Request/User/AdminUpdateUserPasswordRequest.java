package co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User;


import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

@ToString
@Data
@AllArgsConstructor
@NoArgsConstructor
public class AdminUpdateUserPasswordRequest {
    private String email;
}
