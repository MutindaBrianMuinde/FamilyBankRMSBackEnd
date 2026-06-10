package co.ke.emtechhousee.emtr.Auth.User.Request;

public record JwtResponse(
         String token,

         String iat,

         String expat
) {
}
