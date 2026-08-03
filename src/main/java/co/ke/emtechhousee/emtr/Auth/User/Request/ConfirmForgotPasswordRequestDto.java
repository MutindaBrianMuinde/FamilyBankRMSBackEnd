package co.ke.emtechhousee.emtr.Auth.User.Request;

public record ConfirmForgotPasswordRequestDto(
        String otp,
        String email,
        String newPassword
) {
}
