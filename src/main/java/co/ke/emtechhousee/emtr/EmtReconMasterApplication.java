package co.ke.emtechhousee.emtr;

import co.ke.emtechhousee.emtr.Auth.Config.cors.CorsProperties;
import co.ke.emtechhousee.emtr.Auth.Role.*;
import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.Auth.UserPasswords.UserPassword;
import co.ke.emtechhousee.emtr.Auth.Utilities.PasswordUtil;
import co.ke.emtechhousee.emtr.Auth.Utilities.SendCredentialsToEmail;
import co.ke.emtechhousee.emtr.Auth.policies.PoliciesService;
import co.ke.emtechhousee.emtr.Auth.policies.config.DefaultPolicySeeder;
import co.ke.emtechhousee.emtr.Auth.policies.config.PermissionSeederService;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyRoleRepository;
import com.ulisesbocchio.jasyptspringboot.annotation.EnableEncryptableProperties;
import lombok.extern.java.Log;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.retry.annotation.EnableRetry;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;

@SpringBootApplication
@EnableScheduling
@EnableAsync
@EnableRetry
@Log
@EnableEncryptableProperties
@EnableConfigurationProperties(CorsProperties.class)
@EntityScan(basePackages = "co.ke.emtechhousee.emtr.**")
public class EmtReconMasterApplication {
    @Value("${organisation.superUserEmail}")
    private String superUserEmail;
    @Value("${organisation.superUserFirstName}")
    private String superUserFirstName;
    @Value("${organisation.superUserLastName}")
    private String superUserLastName;

    @Value("${organisation.enableMaker}")
    private String enableMaker;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordUtil passwordUtil;

    @Autowired
    private final UserService userService;

    @Autowired
    private final RoleConfigRepository roleConfigRepository;
    private final RoleConfigService roleConfigService;
    private final DefaultPolicySeeder defaultPolicySeeder;
    private final PermissionSeederService permissionSeederService;


    public EmtReconMasterApplication(UserRepository userRepository, UserService userService, RoleConfigRepository roleConfigRepository, RoleConfigService roleConfigService, PermissionSeederService permissionSeederService, DefaultPolicySeeder defaultPolicySeeder) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.roleConfigRepository = roleConfigRepository;
        this.roleConfigService = roleConfigService;
        this.permissionSeederService = permissionSeederService;
        this.defaultPolicySeeder = defaultPolicySeeder;
    }


    public static void main(String[] args) throws IOException {
        SpringApplication.run(EmtReconMasterApplication.class, args);
    }


    private void initRoles() {
        List<RoleConfig> currentRoles = roleConfigRepository.findAll();
        System.out.println("Printing roles");
        System.out.println(Arrays.deepToString(currentRoles.toArray()));
        System.out.println("After Printing roles");

        List<AccessRight> accessRights = Arrays.asList(AccessRight.values());

        log.log(Level.INFO, String.format("Access Rights %s : ", accessRights));
        var role = roleConfigRepository.findByName("SUPER_USER");
        log.warning(String.format("Role config found: %s", role));
//        if (role.isEmpty()) {

//            AtomicReference<RoleConfig> roleConfig = new AtomicReference<>(new RoleConfig());
//            roleConfig.get().setName(ERole.ROLE_SUPERUSER.toString());
////            roleConfig.get().setAccessRights(accessRights);

        permissionSeederService.run();
        var policyis = defaultPolicySeeder.run();

        if (policyis != null) {
            roleConfigService.createRole("SUPER_USER", Set.of(
                    policyis.getId()

            ), "All Configs role");

        }

//        }
    }

    private void initMaker() {
        initRoles();

        roleConfigRepository.findByName("SUPER_USER").ifPresentOrElse(roleConfig -> {
            User superUser = userRepository.findByEmail(superUserEmail.trim())
                    .orElseGet(User::new);

            superUser.setEmail(superUserEmail.trim());
            superUser.setFirstName(superUserFirstName.trim());
            superUser.setLastName(superUserLastName.trim());
            superUser.setStatus("Active");
            superUser.setFirstLogin(1);
            superUser.setRoleConfig(roleConfig);

            UserPassword userPassword = new UserPassword();
            userPassword.setPassword(passwordUtil.encode("12345678"));
            superUser.setPasswords(List.of(userPassword));

            superUser = userRepository.save(superUser);

            log.info("SuperUser created/updated: " + superUser);

            try {
                new SendCredentialsToEmail()
                        .sendMail(superUser.getEmail(),
                                superUser.getFirstName() + " " + superUser.getLastName(),
                                "12345678");
            } catch (Exception e) {
                log.warning("Failed to send email: " + e.getMessage());
            }

        }, () -> log.warning("SUPER_USER role not found"));
    }

        @Bean
        CommandLineRunner runner () {
            return args -> {
                if (enableMaker.equalsIgnoreCase("true")) {
                    log.info("-------------------------init Maker");
                    initMaker();
                }
                System.out.println("Initialization is okay");
            };
        }

    }