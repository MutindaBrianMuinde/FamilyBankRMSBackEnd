package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.repositories.OnboardingBatchRepository;
import co.ke.emtechhousee.emtr.ReconEngine.models.OnboardingBatch;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.ReconEngine.enums.OnboardingStatus;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.web.multipart.MultipartFile;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.time.LocalDateTime;


@Service
@RequiredArgsConstructor
public class OnboardingBatchTracker {

    private final OnboardingBatchRepository repo;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Long start(String fileName, String fileHash, byte[] fileContent, String contentType,
                       ModuleType moduleType, GlMaintenance gl) {
        OnboardingBatch batch = new OnboardingBatch();
        batch.setFileName(fileName);
        batch.setFileHash(fileHash);
        batch.setFileContent(fileContent);
        batch.setContentType(contentType);
        batch.setModuleType(moduleType);
        batch.setGlMaintenance(gl);
        batch.setStartedAt(LocalDateTime.now());
        batch.setStatus(OnboardingStatus.IN_PROGRESS);
        return repo.save(batch).getId();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void complete(Long batchId, int totalRecords, BigDecimal debit, BigDecimal credit) {
        OnboardingBatch batch = repo.getReferenceById(batchId);
        batch.setStatus(OnboardingStatus.COMPLETED);
        batch.setTotalRecords(totalRecords);
        batch.setTotalDebit(debit);
        batch.setTotalCredit(credit);
        batch.setCompletedAt(LocalDateTime.now());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(Long batchId, String reason) {
        OnboardingBatch batch = repo.getReferenceById(batchId);
        batch.setStatus(OnboardingStatus.FAILED);
        batch.setFailureReason(reason);
        batch.setCompletedAt(LocalDateTime.now());
    }
}