package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.services;


import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos.*;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.repository.ReconBranchesRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.DuplicateResourceException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReconBranchesService {
    private final ReconBranchesRepository reconBranchesRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;


    @Transactional
    public BulkBranchResponse assignGlToBranches(BulkBranchRequest request) {
        GlMaintenance gl = glMaintenanceRepository.findById(request.getGlMaintenanceId())
                .orElseThrow(() -> new ResourceNotFoundException("GL not found with id: " + request.getGlMaintenanceId()));
        if (!Boolean.TRUE.equals(gl.getStatus()) || gl.getApprovalStatus() != GlMaintenance.ApprovalStatus.APPROVED) {
            throw new IllegalArgumentException("Cannot assign inactive or unapproved GL: " + gl.getId());
        }

        List<Long> uniqueBranches = request.getBranchIds().stream().distinct().toList();
        List<ReconBranches> branches = new ArrayList<>(reconBranchesRepository.findAllById(uniqueBranches));

        if (branches.size() != uniqueBranches.size()) {
            Set<Long> found = branches.stream()
                    .map(ReconBranches::getId)
                    .collect(Collectors.toSet());
            List<Long> missing = uniqueBranches.stream()
                    .filter(id -> !found.contains(id))
                    .toList();
            throw new ResourceNotFoundException(
                    "The following branch IDs were not found: " + missing);
        }

        List<ReconBranches> alreadyLinked = new ArrayList<>();
        List<ReconBranches> toUpdate      = new ArrayList<>();

        for (ReconBranches branch : branches) {
            boolean alreadyHasGl = branch.getGlMaintenances().stream()
                    .anyMatch(existing -> existing.getId().equals(gl.getId()));
            if (alreadyHasGl) {
                alreadyLinked.add(branch);
            } else {
                toUpdate.add(branch);
            }
        }

        for (ReconBranches branch : toUpdate) {
            branch.getGlMaintenances().add(gl);
        }

        List<ReconBranches> saved = reconBranchesRepository.saveAll(toUpdate);

        return BulkBranchResponse.builder()
                .glMaintenanceId(gl.getId())
                .glName(gl.getGlName())
                .glNumber(gl.getGlNumber())
                .totalRequested(uniqueBranches.size())
                .newLinkedCount(saved.size())
                .existingLinkedCount(alreadyLinked.size())
                .newLinked(saved.stream().map(ReconBranchListItem::new).toList())
                .existingLinked(alreadyLinked.stream().map(ReconBranchListItem::new).toList())
                .build();


    }

    public ReconBranchResponse createBranch(ReconBranchRequest request){
        assertNoDuplicateName(request.getName(), null);
        assertNoDuplicateBranchCode(request.getBranchCode(), null);

        List<GlMaintenance> gls = resolveGls(request.getGlMaintenanceIds());
        ReconBranches branch = new ReconBranches();
        branch.setName(request.getName().trim());
        branch.setBranchCode(request.getBranchCode().trim().toUpperCase());
        branch.setFirstName(request.getFirstName().trim());
        branch.setLastName(request.getLastName().trim());
        branch.setBranchEmail(request.getBranchEmail().trim());
        branch.setGlMaintenances(gls);

        ReconBranches saved = reconBranchesRepository.save(branch);
        log.info("ReconBranch created successfully: id={}", saved.getId());

        return new ReconBranchResponse(saved);

    }

    public ReconBranchResponse getById(Long id) {
        log.debug("Fetching ReconBranch by id={}", id);
        ReconBranches branch = reconBranchesRepository.findByIdWithGls(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ReconBranch not found with id: " + id));
        return new ReconBranchResponse(branch);
    }

    public List<ReconBranchListItem> getByModuleTypeId(Long moduleTypeId) {
        log.debug("Fetching ReconBranches by moduleTypeId={}", moduleTypeId);
        return reconBranchesRepository.findByModuleTypeIdWithGls(moduleTypeId).stream()
                .map(ReconBranchListItem::new)
                .toList();
    }

    public Page<ReconBranchListItem> getAll(String search, Pageable pageable) {
        log.debug("Listing ReconBranches: search={}, page={}", search, pageable.getPageNumber());
        String searchTerm = (search == null || search.isBlank()) ? "" : search;
        return reconBranchesRepository.searchReconBranches(searchTerm, pageable)
                .map(ReconBranchListItem::new);
    }

    public ReconBranchResponse update(Long id, UpdateRequest request) {
        log.info("Updating ReconBranch id={}", id);

        ReconBranches branch = reconBranchesRepository.findByIdWithGls(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ReconBranch not found with id: " + id));

        assertNoDuplicateName(request.getName(), id);
        assertNoDuplicateBranchCode(request.getBranchCode(), id);

        branch.setName(request.getName().trim());
        branch.setBranchCode(request.getBranchCode().trim().toUpperCase());
        branch.setFirstName(request.getFirstName().trim());
        branch.setLastName(request.getLastName().trim());
        branch.setBranchEmail(request.getBranchEmail().trim());

        if (request.getGlMaintenanceIds() != null) {
            List<GlMaintenance> gls = request.getGlMaintenanceIds().isEmpty()
                    ? List.of()
                    : resolveGls(request.getGlMaintenanceIds());
            branch.setGlMaintenances(gls);
        }

        ReconBranches saved = reconBranchesRepository.save(branch);
        log.info("ReconBranch updated successfully: id={}", saved.getId());

        return new ReconBranchResponse(saved);
    }

    @Transactional
    public ReconBranchResponse updateGls(Long id, List<Long> glMaintenanceIds) {
        log.info("Patching GLs for ReconBranch id={}", id);

        ReconBranches branch = reconBranchesRepository.findByIdWithGls(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ReconBranch not found with id: " + id));

        List<GlMaintenance> gls = glMaintenanceIds == null || glMaintenanceIds.isEmpty()
                ? List.of()
                : resolveGls(glMaintenanceIds);

        branch.setGlMaintenances(gls);

        ReconBranches saved = reconBranchesRepository.save(branch);
        log.info("GLs patched for ReconBranch id={}: {} GLs linked", id, gls.size());

        return new ReconBranchResponse(saved);
    }

    public void delete(Long id) {

        ReconBranches branch = reconBranchesRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ReconBranch not found with id: " + id));

        branch.setGlMaintenances(List.of());
        reconBranchesRepository.delete(branch);

        log.info("ReconBranch deleted successfully: id={}", id);
    }


    private void assertNoDuplicateName(String name, Long excludeId) {
        boolean exists = excludeId == null
                ? reconBranchesRepository.existsByNameIgnoreCase(name)
                : reconBranchesRepository.existsByNameIgnoreCaseAndIdNot(name, excludeId);
        if (exists) {
            throw new DuplicateResourceException(
                    "A branch with name '" + name + "' already exists");
        }
    }

    private void assertNoDuplicateBranchCode(String branchCode, Long excludeId) {
        boolean exists = excludeId == null
                ? reconBranchesRepository.existsByBranchCode(branchCode)
                : reconBranchesRepository.existsByBranchCodeAndIdNot(branchCode, excludeId);
        if (exists) {
            throw new DuplicateResourceException(
                    "A branch with code '" + branchCode + "' already exists");
        }
    }

    private List<GlMaintenance> resolveGls(List<Long> glIds) {
        List<Long> uniqueIds = glIds.stream().distinct().toList();

        List<GlMaintenance> found = glMaintenanceRepository.findAllById(uniqueIds);

        if (found.size() != uniqueIds.size()) {
            Set<Long> foundIds = new HashSet<>();
            found.forEach(gl -> foundIds.add(gl.getId()));

            List<Long> missing = uniqueIds.stream()
                    .filter(glId -> !foundIds.contains(glId))
                    .toList();

            throw new ResourceNotFoundException(
                    "The following GL IDs were not found: " + missing);
        }

        List<Long> ineligible = found.stream()
                .filter(gl -> !Boolean.TRUE.equals(gl.getStatus())
                        || gl.getApprovalStatus() != GlMaintenance.ApprovalStatus.APPROVED)
                .map(GlMaintenance::getId)
                .toList();

        if (!ineligible.isEmpty()) {
            throw new IllegalArgumentException(
                    "The following GL IDs are inactive or not approved: " + ineligible);
        }

        return found;
    }
}
