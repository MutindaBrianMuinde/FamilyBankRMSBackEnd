package co.ke.emtechhousee.emtr.Auth.Otp;

import co.ke.emtechhousee.emtr.exceptions.custom.MaximumRetriesException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.crossstore.ChangeSetPersister;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Random;

@Service
//@AllArgsConstructor
@Slf4j
@RequiredArgsConstructor
public class OtpService {
    private final OtpRepository otpRepository;
    private final TaskScheduler taskScheduler;

    @Value("${jwt.jwtSecret}")
    private String jwtSecret;
    @Value("${jwt.otpExpiryInSeconds}")
    private Integer otpExpiryTime;

    public String generateOTP(String email, String jwt) {
        invalidateAllOtps(email);
        String otp = generateOTP();
        Otp otpObj = new Otp();
        otpObj.setJwt(jwt);
        otpObj.setEmail(email);
        otpObj.setIsValid(true);
        otpObj.setRetries(0);
        otpObj.setOtpValue(otp);
        otpRepository.save(otpObj);
        otpExpiry(email);
        return otp;
    }

    public String generateOTP(String email) throws ChangeSetPersister.NotFoundException {
        List<Otp> otps = otpRepository.findTopByEmailOrderByIdDesc(email);
        if (otps.isEmpty()) {
            throw new ChangeSetPersister.NotFoundException();
        }
        Otp otp = otps.get(0);
        String otpValue = generateOTP();
        otp.setOtpValue(otpValue);
        otp.setIsValid(false);
        otpRepository.save(otp);
        return otpValue;
    }

    public void saveToken(String email, String jwt, String refreshToken) {
        deletePreviousTokens(email);
        Otp otp = new Otp();
        otp.setEmail(email);
        otp.setOtpValue(null);
        otp.setJwt(jwt);
        otp.setRefreshToken(refreshToken);
        otp.setRetries(0);
        otp.setIsValid(true);
        otpRepository.save(otp);
    }

    public Boolean validateOtp(String email, String otp) throws MaximumRetriesException {
        List<Otp> lastOtp = otpRepository.findTopByEmailOrderByIdDesc(email);
        if (lastOtp.isEmpty()) {
            return false;
        } else {
            Otp otpObj = lastOtp.get(0);

            if (otpObj.getRetries() >= 5) {
                throw new MaximumRetriesException();
            }

//            Boolean status = otpObj.getIsValid() && !Objects.isNull(otpObj.getOtpValue()) && otpObj.getOtpValue().equals(otp);
            boolean status = Boolean.TRUE.equals(otpObj.getIsValid())
                    && otpObj.getOtpValue() != null
                    && otpObj.getOtpValue().equals(otp);

            if (status) {
                invalidateAllOtps(email);
            } else {
                otpObj.setRetries(otpObj.getRetries() + 1);
            }

            return status;
        }
    }

    public void invalidateAllOtps(String email) {
        List<Otp> otps = otpRepository.findAllByEmail(email);
        otps = otps.stream().peek(otp -> otp.setIsValid(false)).toList();
        otpRepository.saveAll(otps);
    }

    public void deletePreviousTokens(String email) {
        this.otpRepository.deleteAllByEmail(email);
    }

    public boolean validateLoginRetries(String email) {
        List<Otp> lastSignin = otpRepository.findTopByEmailOrderByIdDesc(email);
        Otp otp;
        if (lastSignin.isEmpty() || !Objects.isNull(lastSignin.get(0).getJwt())) {
            otp = new Otp();
            otp.setRetries(1);
            otp.setEmail(email);
        } else {
            otp = lastSignin.get(0);
            otp.setRetries(otp.getRetries() + 1);
        }

        if (otp.getRetries() >= 6) {
            return false;
        } else {
            otpRepository.save(otp);
            return true;
        }
    }

    public Otp getRetryCount(String email){
        List<Otp> lastSignin = otpRepository.findTopByEmailOrderByIdDesc(email);
        Otp otp;
        if (lastSignin.isEmpty() || !Objects.isNull(lastSignin.get(0).getJwt())) {
            otp = new Otp();
            otp.setRetries(1);
            return otp;
        } else {
            otp = lastSignin.get(0);
            otp.setRetries(otp.getRetries() + 1);
            return otp;
        }
    }

    public void resetAllRetries(String email) {
        otpRepository.updateRetries(email);
    }

    private String generateOTP() {
        String numbers = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
        Random rndm_method = new Random();
        char[] otp = new char[6];
        for (int i = 0; i < 6; i++) {
            otp[i] = numbers.charAt(rndm_method.nextInt(numbers.length()));
        }
        return new String(otp);
    }

    public Boolean validateJwtToken(String jwt, String expectedType) {
        log.info("Validating");

        if ("Access".equalsIgnoreCase(expectedType)) {
            Claims claims = Jwts.parserBuilder().setSigningKey(jwtSecret)
                    .build().parseClaimsJws(jwt).getBody();
            var actualType = claims.get("type", String.class);
            var acces = actualType.equalsIgnoreCase("access_token");
            log.warn("valid access? {} ", acces);
            return acces;
        } else if ("Refresh".equalsIgnoreCase(expectedType)) {
            Claims claims = Jwts.parserBuilder().setSigningKey(jwtSecret).build().parseClaimsJws(jwt).getBody();
            var actualType = claims.get("type", String.class);

            return actualType.equalsIgnoreCase("refresh_token");
        }else if ("OTP_access".equalsIgnoreCase(expectedType)) {
            Claims claims = Jwts.parserBuilder().setSigningKey(jwtSecret).build().parseClaimsJws(jwt).getBody();
            var actualType = claims.get("type", String.class);

            return actualType.equalsIgnoreCase("OTP_access_token");}
        log.warn("retun {} ", false);
        return false;
    }
    public void otpExpiry(String email){

       taskScheduler.schedule(()-> otpRepository.deleteAllByEmail(email), Instant.now().plusSeconds(otpExpiryTime));
    }


}
