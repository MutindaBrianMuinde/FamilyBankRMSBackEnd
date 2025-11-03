package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service;

import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.CustomerExceptions.GenericException;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.DTOs.SubsidiaryRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.SubsidiaryConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.SubsidiaryConfigRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class SubsidiaryConfigImpl implements SubsidiaryConfigService{
    private final UserRepository userRepo;
    private final SubsidiaryConfigRepo subsidiaryConfigRepo;


    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }

    @Override
    public void create(SubsidiaryRequestDTO dto) throws GenericException {
        if (subsidiaryConfigRepo.findBySubsidiaryCode(dto.getSubsidiaryCode()).isPresent()) {
            throw new GenericException("Code " + dto.getSubsidiaryCode() + " already exists");
        }
        SubsidiaryConfig subsidiaryConfig = new SubsidiaryConfig();
        BeanUtils.copyProperties(dto, subsidiaryConfig);
        subsidiaryConfig.setCreatedBy(getFullNameOrEmail());
        subsidiaryConfigRepo.save(subsidiaryConfig);
    }


    @Override
    public SubsidiaryConfig update(Long id, SubsidiaryRequestDTO dto) throws GenericException {
        return null;
    }

    @Override
    public void softDelete(Long id) throws GenericException {

    }

    @Override
    public SubsidiaryConfig findById(Long id) throws GenericException {
        return null;
    }

    @Override
    public List<SubsidiaryConfig> findAll() {
        return List.of();
    }
}
