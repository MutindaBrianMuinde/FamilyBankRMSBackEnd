package co.ke.emtechhousee.emtr.Auth.policies.config;

import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PermissionsRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PoliciesRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class PermissionSeederService  {

    private final PermissionsRepository permissionsRepository;
    private final PoliciesRepository policiesRepository;

    public void run() {
        List<Permissions> defaults = PermissionDefaults.getPermissions();
        log.info("Default permissions count: " + defaults.size());

        List<String> existing = permissionsRepository.findAll()
                .stream()
                .map(Permissions::getPermissionName)
                .toList();

        List<Permissions> missing = defaults.stream()
                .filter(p -> !existing.contains(p.getPermissionName()))
                .toList();

        log.info("Missing permissions count: " + missing.size());

        if (!missing.isEmpty()) {
            missing.forEach(p -> log.info("Seeding permission: " + p.getPermissionName()));
            permissionsRepository.saveAll(missing);
            log.info("Saved all missing permissions");
        } else {
            log.info("No permissions to seed");
        }
    }
}