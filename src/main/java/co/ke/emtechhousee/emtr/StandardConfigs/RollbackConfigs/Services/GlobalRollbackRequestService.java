package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Services;

//import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;


import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.CreateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.GlobalRollbackResponseDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.UpdateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.VerifyRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.GlobalRollbackRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.RequestStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

public interface GlobalRollbackRequestService {


    @Transactional
    GlobalRollbackResponseDTO createRequest(CreateRollbackRequestDto dto);

//    Page<GlobalRollbackResponseDTO> getAllRequests(Pageable pageable);

    Page<GlobalRollbackResponseDTO> getAllRequests(RequestStatus requestStatus, LocalDate dateFrom, LocalDate dateTo,
                                                   LocalDate reconDate, String requestedBy, String verifiedBy,
                                                   LocalDate verifiedFrom, LocalDate verifiedTo, Pageable pageable);

    GlobalRollbackResponseDTO getRequestById(Long id);

    @Transactional
    GlobalRollbackRequest verifyRequest(VerifyRollbackRequestDto verifyRollbackRequestDto);

    @Transactional
    GlobalRollbackRequest processRequest(Long id, LocalDate lastRollBackDate);

    GlobalRollbackRequest updateRequest(Long glMaintanceId, UpdateRollbackRequestDto dto);
}

