package co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Services;

//import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;


import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.DTO.CreateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.DTO.GlobalRollbackResponseDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.DTO.VerifyRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.GlobalRollbackRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.ProcessingStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.RequestStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.enums.RollBackType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;
@Service
public interface GlobalRollbackRequestService {


    GlobalRollbackResponseDTO createRequest(CreateRollbackRequestDto dto, RollBackType rollBackType);

//    Page<GlobalRollbackResponseDTO> getAllRequests(Pageable pageable);

    Page<GlobalRollbackResponseDTO> getAllRequests(String searchTerm,RequestStatus requestStatus, LocalDate dateFrom, LocalDate dateTo,
                                                   LocalDate reconDate, String requestedBy, String verifiedBy,
                                                   LocalDate verifiedFrom, LocalDate verifiedTo, Pageable pageable);

    GlobalRollbackResponseDTO getRequestById(Long id);

    @Transactional
    GlobalRollbackRequest verifyRequest(VerifyRollbackRequestDto verifyRollbackRequestDto,RollBackType rollBackType);
//
//    @Transactional
//    GlobalRollbackRequest processRequest(Long id, LocalDate lastRollBackDate);

    GlobalRollbackResponseDTO updateRequest(Long glMaintanceId, CreateRollbackRequestDto dto);
    Optional<GlobalRollbackRequest> getRequestByModuleTypeAndStatus(ModuleType moduleType, ProcessingStatus processingStatus);
    Optional<GlobalRollbackRequest> getRequestByModuleTypeAndStatuses(
            ModuleType moduleType,
            Collection<ProcessingStatus> processingStatuses
    );
}

