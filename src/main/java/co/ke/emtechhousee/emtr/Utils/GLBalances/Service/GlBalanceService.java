package co.ke.emtechhousee.emtr.Utils.GLBalances.Service;

import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.repository.ReconBranchesRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceRequestDTO;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceResponseDTO;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.Balances;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import co.ke.emtechhousee.emtr.exceptions.custom.InvalidDateFormatException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class GlBalanceService {

    private final GLBalanceRepository glBalanceRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ModuleSessionRepository moduleSessionRepository;
    private final UserRepository userRepository;
    private final FileConfigRepository fileConfigRepository;
    private final ReconBranchesRepository reconBranchesRepository;

    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName())
                .orElse(email);
    }

    @Transactional
    public void saveGlBalances(List<GLBalance> glBalances) {
        if (glBalances.isEmpty()) return;

        log.info("Persisting {} GL balances", glBalances.size());
        for (GLBalance incoming : glBalances) {
            findExisting(incoming)
                    .ifPresentOrElse(existing -> {
                        existing.setOpeningBalance(incoming.getOpeningBalance() != null ? incoming.getOpeningBalance() : existing.getOpeningBalance());
                        existing.setClosingBalance(incoming.getClosingBalance() != null ? incoming.getClosingBalance() : existing.getClosingBalance());
                        existing.setGlMaintenance(incoming.getGlMaintenance());
                        existing.setModuleType(incoming.getModuleType());
                        existing.setFileType(incoming.getFileType());
                        existing.setTag(incoming.getTag());
                        glBalanceRepository.save(existing);
                        log.debug("Updated GLBalance id={} glAccount={} session={}",
                                existing.getId(), existing.getGlAccount(),
                                existing.getSession() != null ? existing.getSession().getSessionName() : "none");
                    }, () -> {
                        glBalanceRepository.save(incoming);
                    });
        }
    }

    private Optional<GLBalance> findExisting(GLBalance incoming) {

        if (incoming.getBranch() != null) {
            if (incoming.getSession() != null) {
                return glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceTypeAndBranch_IdAndCurrency_IdAndSession_Id(incoming.getGlMaintenance().getId(), incoming.getReconDate(), incoming.getSourceType(), incoming.getBranch().getId(), incoming.getCurrency().getId(), incoming.getSession().getId());
            }
            return glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceTypeAndBranch_IdAndCurrency_IdAndSessionIsNull(incoming.getGlMaintenance().getId(), incoming.getReconDate(), incoming.getSourceType(), incoming.getBranch().getId(), incoming.getCurrency().getId());
        }

        if (incoming.getSourceType() == SourceType.OTHER) {
            String customSource = normalizeCustomSourceValue(incoming.getCustomSource());
            if (incoming.getSession() != null) {
                return glBalanceRepository.findByGlAccountAndReconDateAndSourceTypeAndNormalizedCustomSourceAndSession(incoming.getGlAccount(), incoming.getReconDate(), incoming.getSourceType(), customSource, incoming.getSession());
            }
            return glBalanceRepository.findByGlAccountAndReconDateAndSourceTypeAndNormalizedCustomSourceAndSessionIsNull(incoming.getGlAccount(), incoming.getReconDate(), incoming.getSourceType(), customSource);
        }

        if ((incoming.getFileType() != null && !incoming.getFileType().isBlank())
                || (incoming.getTag() != null && !incoming.getTag().isBlank())) {
            List<GLBalance> candidates = incoming.getSession() != null ? glBalanceRepository.findAllByGlMaintenance_IdAndReconDateAndSourceTypeAndSession_Id(incoming.getGlMaintenance().getId(), incoming.getReconDate(), incoming.getSourceType(), incoming.getSession().getId())
                    : glBalanceRepository.findAllByGlMaintenance_IdAndReconDateAndSourceType(incoming.getGlMaintenance().getId(), incoming.getReconDate(), incoming.getSourceType());

            String incomingType = incoming.getFileType() == null ? "" : incoming.getFileType().trim().toLowerCase();
            String incomingTag = incoming.getTag() == null ? "" : incoming.getTag().trim().toLowerCase();

            return candidates.stream()
                    .filter(existing -> {
                        String existingType = existing.getFileType() == null ? "" : existing.getFileType().trim().toLowerCase();
                        String existingTag = existing.getTag() == null ? "" : existing.getTag().trim().toLowerCase();
                        return existingType.equals(incomingType) && existingTag.equals(incomingTag);
                    })
                    .findFirst();
        }

        if (incoming.getSession() != null) {
            return glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceTypeAndSession_Id(incoming.getGlMaintenance().getId(), incoming.getReconDate(), incoming.getSourceType(), incoming.getSession().getId());
        }
        return glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceType(incoming.getGlMaintenance().getId(), incoming.getReconDate(), incoming.getSourceType());
    }

    @Transactional
    public EntityResponse<ManualBalanceResponseDTO> manuallyInsertBalance(ManualBalanceRequestDTO request) throws ParseException {
        GLBalance incoming = buildBalanceFromRequest(request);

        if (findExistingForManualSource(incoming).isPresent()) {
            throw new DuplicateKeyException(buildSourceConflictMessage(incoming));
        }

        GLBalance savedBalance = glBalanceRepository.save(incoming);

        log.info("Manual balance created for gl={} reconDate={} sourceType={} session={}",
                savedBalance.getGlAccount(),
                request.getReconDate(),
                request.getSourceType(),
                savedBalance.getSession() != null ? savedBalance.getSession().getSessionName() : "none");

        return EntityResponse.<ManualBalanceResponseDTO>builder()
                .message("Balance saved successfully")
                .entity(toManualBalanceResponse(savedBalance))
                .statusCode(200)
                .reconStatus(true)
                .reconDate(savedBalance.getReconDate())
                .build();
    }

    @Transactional
    public ManualBalanceResponseDTO updateManualBalance(Long id, ManualBalanceRequestDTO request) throws ParseException {
        GLBalance existing = glBalanceRepository.findByIdAndManuallyInsertedTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Balance not found with id: " + id));

        GLBalance incoming = buildBalanceFromRequest(request);
        Optional<GLBalance> duplicate = findExistingForManualSource(incoming);

        if (duplicate.isPresent() && !Objects.equals(duplicate.get().getId(), existing.getId())) {
            throw new DuplicateKeyException(buildSourceConflictMessage(incoming));
        }

        existing.setGlAccount(incoming.getGlAccount());
        existing.setGlMaintenance(incoming.getGlMaintenance());
        existing.setModuleType(incoming.getModuleType());
        existing.setReconDate(incoming.getReconDate());
        existing.setSourceType(incoming.getSourceType());
        existing.setSession(incoming.getSession());
        existing.setBranch(incoming.getBranch());
        existing.setCustomSource(incoming.getCustomSource());
        existing.setTag(incoming.getTag());
        existing.setOpeningBalance(incoming.getOpeningBalance());
        existing.setClosingBalance(incoming.getClosingBalance());
        existing.setApprovalStatus(GLBalance.ApprovalStatus.PENDING);
        existing.setReason(null);
        existing.setVerifiedBy(null);
        existing.setStatus(false);
        existing.setUpdatedBy(getFullNameOrEmail());

        GLBalance updated = glBalanceRepository.save(existing);

        log.info("Manual balance updated for id={} gl={} reconDate={} sourceType={}",
                updated.getId(),
                updated.getGlAccount(),
                request.getReconDate(),
                request.getSourceType());

        return toManualBalanceResponse(updated);
    }

    @Transactional
    public ManualBalanceResponseDTO getManualBalanceById(Long id) {
        GLBalance balance = glBalanceRepository.findByIdAndManuallyInsertedTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Balance not found with id: " + id));
        return toManualBalanceResponse(balance);
    }

    @Transactional
    public Page<ManualBalanceResponseDTO> getManualBalances(Pageable pageable) {
        return glBalanceRepository.findByManuallyInsertedTrue(pageable)
                .map(this::toManualBalanceResponse);
    }

    @Transactional
    public Page<ManualBalanceResponseDTO> getManualBalancesByApprovalStatus(GLBalance.ApprovalStatus approvalStatus, Pageable pageable) {
        return glBalanceRepository.findByManuallyInsertedTrueAndApprovalStatus(approvalStatus, pageable)
                .map(this::toManualBalanceResponse);
    }

    @Transactional
    public ManualBalanceResponseDTO approveManualBalance(Long id) {
        GLBalance balance = glBalanceRepository.findByIdAndManuallyInsertedTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Balance not found with id: " + id));

        if (balance.getApprovalStatus() != GLBalance.ApprovalStatus.PENDING) {
            throw new ResourceNotFoundException("Only pending manual balances can be approved");
        }

        String checker = getFullNameOrEmail();
        balance.setApprovalStatus(GLBalance.ApprovalStatus.APPROVED);
        balance.setStatus(true);
        balance.setVerifiedBy(checker);
        balance.setUpdatedBy(checker);

        log.info("Manual balance approved for id={} by={}", balance.getId(), checker);
        return toManualBalanceResponse(glBalanceRepository.save(balance));
    }

    @Transactional
    public ManualBalanceResponseDTO rejectManualBalance(Long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Rejection reason is required and cannot be empty");
        }

        GLBalance balance = glBalanceRepository.findByIdAndManuallyInsertedTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Balance not found with id: " + id));

        if (balance.getApprovalStatus() != GLBalance.ApprovalStatus.PENDING) {
            throw new ResourceNotFoundException("Only pending manual balances can be rejected");
        }

        String checker = getFullNameOrEmail();
        balance.setApprovalStatus(GLBalance.ApprovalStatus.REJECTED);
        balance.setReason(reason.trim());
        balance.setVerifiedBy(checker);
        balance.setUpdatedBy(checker);
        balance.setStatus(false);

        log.info("Manual balance rejected for id={} by={}", balance.getId(), checker);
        return toManualBalanceResponse(glBalanceRepository.save(balance));
    }

    @Transactional
    public void deleteManualBalance(Long id) {
        GLBalance balance = glBalanceRepository.findByIdAndManuallyInsertedTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Balance not found with id: " + id));

        balance.setDeletedBy(getFullNameOrEmail());
        glBalanceRepository.delete(balance);
        log.info("Manual balance deleted for id={} gl={} reconDate={} sourceType={}",
                balance.getId(),
                balance.getGlAccount(),
                formatReconDate(balance.getReconDate()),
                balance.getSourceType());
    }


    public GLBalance findByGlMaintenanceIdAndReconDateAndSourceType(Long glId,Date reconDate,SourceType sourceType) {
        log.warn("glbalance request :::glid-->{}  reconDate--> {}  sourceType-->{}", glId, reconDate, sourceType);
        return glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceType(
             glId,reconDate,sourceType
        ).orElseThrow(()->new ResourceNotFoundException("GL Balance not found"));
    }

    private String buildSourceConflictMessage(GLBalance balance) {
        if (balance.getSourceType() == SourceType.OTHER) {
            return String.format(
                    "A balance already exists for GL %s with assigned balance name %s",
                    balance.getGlAccount(),
                    balance.getCustomSource()
            );
        }

        return String.format(
                "A balance already exists for GL %s with source type %s",
                balance.getGlAccount(),
                balance.getSourceType()
        );
    }

    private Optional<GLBalance> findExistingForManualSource(GLBalance incoming) {

        if (incoming.getSourceType() == SourceType.OTHER) {

            if (incoming.getBranch() != null) {
                return glBalanceRepository.findByGlAccountAndSourceTypeAndBranchAndNormalizedCustomSource(incoming.getGlAccount(), incoming.getSourceType(), incoming.getBranch(), normalizeCustomSourceValue(incoming.getCustomSource())).stream().findFirst();
            }

            return glBalanceRepository.findByGlAccountAndSourceTypeAndNormalizedCustomSource(
                            incoming.getGlAccount(),
                            incoming.getSourceType(),
                            normalizeCustomSourceValue(incoming.getCustomSource())
                    )
                    .stream()
                    .findFirst();
        }

        if (incoming.getBranch() != null) {
            return glBalanceRepository.findFirstByGlAccountAndSourceTypeAndBranch(
                    incoming.getGlAccount(),
                    incoming.getSourceType(),
                    incoming.getBranch()
            );
        }

        return glBalanceRepository.findFirstByGlAccountAndSourceType(
                incoming.getGlAccount(),
                incoming.getSourceType()
        );
    }

    private GLBalance updateExistingBalance(GLBalance existing, GLBalance incoming) {
        if (incoming.getOpeningBalance() != null) {
            existing.setOpeningBalance(incoming.getOpeningBalance());
        }
        if (incoming.getClosingBalance() != null) {
            existing.setClosingBalance(incoming.getClosingBalance());
        }

        existing.setGlMaintenance(incoming.getGlMaintenance());
        existing.setModuleType(incoming.getModuleType());
        existing.setCustomSource(incoming.getCustomSource());
        existing.setManuallyInserted(true);
        return glBalanceRepository.save(existing);
    }

    private ModuleSession resolveSession(Long sessionId, GlMaintenance glMaintenance) {
        if (sessionId == null) {
            return null;
        }

        ModuleSession session = moduleSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Module session not found with id: " + sessionId));

        if (!Objects.equals(session.getModuleType().getId(), glMaintenance.getModuleType().getId())) {
            throw new IllegalArgumentException("Selected session does not belong to the GL's module");
        }

        return session;
    }

    private Date parseReconDate(String reconDate) throws ParseException {
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
        dateFormat.setLenient(false);
        Date parsedDate = dateFormat.parse(reconDate);
        if (!dateFormat.format(parsedDate).equals(reconDate)) {
            throw new InvalidDateFormatException();
        }
        return parsedDate;
    }

    private GLBalance buildBalanceFromRequest(ManualBalanceRequestDTO request) throws ParseException {
        if (request.getOpeningBalance() == null && request.getClosingBalance() == null) {
            throw new IllegalArgumentException("At least one of openingBalance or closingBalance must be provided");
        }

        String customSource = normalizeOptionalText(request.getCustomSource());
        String fileTag = normalizeOptionalText(request.getFileTag());
        if (request.getSourceType() == SourceType.OTHER && customSource == null) {
            throw new IllegalArgumentException("customSource is required when sourceType is OTHER");
        }

        GlMaintenance glMaintenance = glMaintenanceRepository.findById(request.getGlMaintenanceId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "GL Maintenance not found with id: " + request.getGlMaintenanceId()));

        List<FileConfig> configs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(
                glMaintenance.getId(), request.getSourceType());

        FileConfig fileConfig = matchFileConfig(configs, request.getFileTag());

        Date reconDate = parseReconDate(request.getReconDate());
        ModuleSession session = resolveSession(request.getSessionId(), glMaintenance);

        ReconBranches branch = null;
        if (request.getBranchId() != null) {
            branch = reconBranchesRepository.findById(request.getBranchId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Branch not found with id: " + request.getBranchId()));
        }

        return GLBalance.builder()
                .glAccount(glMaintenance.getGlNumber())
                .glMaintenance(glMaintenance)
                .moduleType(glMaintenance.getModuleType())
                .sourceType(request.getSourceType())
                .reconDate(reconDate)
                .session(session)
                .branch(branch)
                .customSource(customSource)
                .tag(fileTag)
                .fileConfig(fileConfig)
                .openingBalance(request.getOpeningBalance())
                .closingBalance(request.getClosingBalance())
                .manuallyInserted(true)
                .status(false)
                .approvalStatus(GLBalance.ApprovalStatus.PENDING)
                .requestedBy(getFullNameOrEmail())
                .createdBy(getFullNameOrEmail())
                .build();
    }

    private ManualBalanceResponseDTO toManualBalanceResponse(GLBalance balance) {
        return ManualBalanceResponseDTO.builder()
                .id(balance.getId())
                .glAccount(balance.getGlAccount())
                .glMaintenanceId(balance.getGlMaintenance() != null ? balance.getGlMaintenance().getId() : null)
                .glName(balance.getGlMaintenance() != null ? balance.getGlMaintenance().getGlName() : null)
                .moduleTypeId(balance.getModuleType() != null ? balance.getModuleType().getId() : null)
                .moduleName(balance.getModuleType() != null ? balance.getModuleType().getModuleName() : null)
                .openingBalance(balance.getOpeningBalance())
                .closingBalance(balance.getClosingBalance())
                .sourceType(balance.getSourceType())
                .reconDate(formatReconDate(balance.getReconDate()))
                .sessionId(balance.getSession() != null ? balance.getSession().getId() : null)
                .sessionName(balance.getSession() != null ? balance.getSession().getSessionName() : null)
                .branchId(balance.getBranch() != null ? balance.getBranch().getId() : null)
                .branchName(balance.getBranch() != null ? balance.getBranch().getName() : null)
                .customSource(balance.getCustomSource())
                .fileTag(balance.getTag())
                .manuallyInserted(Boolean.TRUE.equals(balance.getManuallyInserted()))
                .status(Boolean.TRUE.equals(balance.getStatus()))
                .approvalStatus(balance.getApprovalStatus())
                .createdBy(balance.getCreatedBy())
                .verifiedBy(balance.getVerifiedBy())
                .reason(balance.getReason())
                .build();
    }

    private String formatReconDate(Date reconDate) {
        if (reconDate == null) {
            return null;
        }
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
        return dateFormat.format(reconDate);
    }

    private String normalizeOptionalText(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private String normalizeCustomSourceValue(String value) {
        String normalized = normalizeOptionalText(value);
        if (normalized == null) {
            throw new IllegalArgumentException("customSource is required when sourceType is OTHER");
        }
        return normalized;
    }

    private FileConfig matchFileConfig(List<FileConfig> configs, String tag) {
        if (tag == null || configs == null || configs.isEmpty()) {
            return null;
        }

        return configs.stream()
                .filter(fc -> {
                    if (fc.getFileName() == null) {
                        return false;
                    }
                    String cFileName = fc.getFileName().replaceAll("\\{.*?\\}", "").trim();
                    return !cFileName.isEmpty() && tag.contains(cFileName);
                })
                .findFirst()
                .orElse(null);
    }
}
