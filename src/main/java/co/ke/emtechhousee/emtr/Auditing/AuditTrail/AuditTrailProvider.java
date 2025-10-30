package co.ke.emtechhousee.emtr.Auditing.AuditTrail;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AuditTrailProvider {
    private final AuditTrailRepo auditTrailRepo;

    /**
     *
     * @param module : the module that is being involved e.g AUTHENTICATION,
     *               ATM_RECON, EQUITEL_AIRTIME, etc.
     * @param val: A list of the message you want to be stored as the audit.
     *           e.g verifying transaction with rrn 44545567
     */
    public void log(String module, String ...val) {
        AuditTrail auditTrail = new AuditTrail();
        String userEmail, device = "", ipAddress = "";
        try {
            HttpServletRequest request = ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest();
            ipAddress = request.getRemoteAddr();
            device = request.getHeader("User-Agent");

            userEmail = ((UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getUsername();


        } catch (NullPointerException | ClassCastException ignored1) {
            userEmail = "SYSTEM";
        }

        auditTrail.setModule(module);
        auditTrail.setDevice(device);
        auditTrail.setIpAddress(ipAddress);
        auditTrail.setUserEmail(userEmail);
        auditTrail.setActivity(Arrays.stream(val).map(str-> Objects.isNull(str) ? "" : str).collect(Collectors.joining(" ")));
        auditTrailRepo.save(auditTrail);
    }

}
