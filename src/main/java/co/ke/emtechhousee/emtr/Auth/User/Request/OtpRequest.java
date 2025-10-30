package co.ke.emtechhousee.emtr.Auth.User.Request;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class OtpRequest{
    @Sanitize
    private String otp;
    private String email;
}