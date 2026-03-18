package co.ke.emtechhousee.emtr.settlements.configurations.branches;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.SubsidiaryConfigRepo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class BranchService {

    private final BranchRepository branchRepository;
    private final SubsidiaryConfigRepo subsidiaryConfigRepo;
    private final ModuleTypeRepo moduleTypeRepo;
    private final GlMaintenanceRepository glMaintenanceRepository;

    public BranchService(BranchRepository branchRepository, SubsidiaryConfigRepo subsidiaryConfigRepo, ModuleTypeRepo moduleTypeRepo, GlMaintenanceRepository glMaintenanceRepository) {
        this.branchRepository = branchRepository;
        this.subsidiaryConfigRepo = subsidiaryConfigRepo;
        this.moduleTypeRepo = moduleTypeRepo;
        this.glMaintenanceRepository = glMaintenanceRepository;
    }


}
