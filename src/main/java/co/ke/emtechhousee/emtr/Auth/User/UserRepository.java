package co.ke.emtechhousee.emtr.Auth.User;

import jakarta.transaction.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor {
    Optional<User> findByEmail(@NonNull String e);

    Page<User> findByStatus(@NonNull String s, Pageable pageable);

    @Transactional
    @Modifying
    @Query("UPDATE User u SET u.hasAcceptedTerms = true")
    void acceptTerms();

    @Query("SELECT u.status AS status, COUNT(u.status) AS count " +
            "FROM User u " +
            "GROUP BY u.status")
    List<Analytics> getAnalytics();
    Optional<User> findByRoleConfig_Id(Long roleConfigId);

    interface Analytics {
        String getStatus();
        Integer getCount();
    }
}
