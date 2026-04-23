package co.ke.emtechhousee.emtr.Auth.Role.entitiescount;

import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigRepository;
import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.request.CountRequest;
import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.responses.CountResponse;
import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.enums.CountEntityType;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PoliciesRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CountService {
    private final CountRepository countRepository;
    private final RoleConfigRepository roleConfigRepository;
    private final UserRepository userRepository;
    private final PoliciesRepository policiesRepository;
    public CountResponse getRoleCount(LocalDate dateOfCount, CountEntityType countEntityType) {
        if(dateOfCount==null){
            return CountResponse.fromEntity(countRepository.findByDateOfCountAndCountEntityType(LocalDate.now(),countEntityType).orElse(new CountEntity()));
        }else {
            return CountResponse.fromEntity(countRepository.findByDateOfCountAndCountEntityType(dateOfCount,countEntityType).orElse(new CountEntity()));
        }
    }

    public void calculateCounts(CountRequest countRequest,CountEntityType countEntityType){
        var count=buildCount(countRequest, countEntityType);
        countRepository.save(count);

    }
    @Scheduled(cron = "0 0 * * * *")
    public void calculateCountsAsynch() {

        List<CountEntity> counts = List.of(
                buildCount(roleConfigRepository.getRoleCounts(), CountEntityType.ROLE),
                buildCount(userRepository.getUserCounts(), CountEntityType.USER),
                buildCount(policiesRepository.getPolicyCounts(), CountEntityType.POLICIES)
        );

        countRepository.saveAll(counts);
    }

    private CountEntity buildCount(CountRequest countRequest,CountEntityType countEntityType) {

        CountEntity entity = countRepository
                .findByDateOfCountAndCountEntityType(LocalDate.now(), countEntityType)
                .orElse(new CountEntity());

        entity.setCountEntityType(countEntityType);
        entity.setTotalCount(countRequest.totalCount());
        entity.setActiveCount(countRequest.activeCount());
        entity.setInactiveCount(countRequest.inactiveCount());
        entity.setDeletedCount(countRequest.deletedCount());
        entity.setApprovedCount(countRequest.approvedCount());
        entity.setRejectedCount(countRequest.rejectedCount());
        entity.setPendingUpdateCount(countRequest.pendingUpdateCount());
        entity.setPendingOnboardingCount(countRequest.pendingOnboardingCount());
        entity.setDateOfCount(LocalDate.now());
        entity.setTimeOfCount(LocalDateTime.now());
        return entity;
    }
}
