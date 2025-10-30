package co.ke.emtechhousee.emtr.Auth.Role;

import lombok.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public interface RoleConfigRepository extends JpaRepository<RoleConfig, Long> {
    List<RoleConfig> findByStatus(@NonNull Integer status);

    @Query(nativeQuery = true, value = "select * from role_config where name = :name limit 1")
    Optional<RoleConfig> findByName(@NonNull String name);

    Optional<RoleConfig> findById(@NonNull Long id);

    @Query(nativeQuery = true, value = "select email from user_config uc join user_role_config urc on uc.id = urc.user join role_config rc on rc.id = urc.role where access_rights regexp 'REVIEW_ATM_RECON'")
    Set<String> getAllATMReviewer();

    @Query(nativeQuery = true, value = "select email from user_config uc join user_role_config urc on uc.id = urc.user join role_config rc on rc.id = urc.role where rc.name regexp 'ADMIN'")
    Set<String> getAllAdmins();
    interface Reviewer{
       String getEmail();
    }
}
