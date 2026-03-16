package co.ke.emtechhousee.emtr.Auth.User;

import jakarta.transaction.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(@NonNull String e);

    Page<User> findByStatus(@NonNull String s, Pageable pageable);

    @Transactional
    @Modifying
    @Query(nativeQuery = true, value = "update user_config set has_accepted_terms = true")
    void acceptTerms();

    @Query(nativeQuery = true, value = "select status, count(status) as `count` from user_config group by status")
    List<Analytics> getAnalytics();

    Optional<User> findByRoleConfig_Id(Long roleConfigId);

    interface Analytics {
        String getStatus();
        Integer getCount();
    }
}
