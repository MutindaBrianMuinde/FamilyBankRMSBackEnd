// HttumService.java - FULL CLASS (Part 1 - due to length, split into 2 parts)
package co.ke.emtechhousee.emtr.Utils.Httum;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.AuthenticationModule.utils.EntityResponse;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsRepository;
import co.ke.emtechhousee.emtr.Utils.Analytics.TransactionDTO;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.HttumConfig;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.TransactionHeader;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.TransactionParticular;
import co.ke.emtechhousee.emtr.Utils.Httum.Repo.TransactionHeaderRepo;
import co.ke.emtechhousee.emtr.Utils.Httum.Repo.TransactionParticularRepo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class HttumService {

    @Autowired
    TransactionHeaderRepo transactionHeaderRepo;

    @Autowired
    AuditTrailProvider audit;

    @Autowired
    TransactionParticularRepo transactionParticularRepo;

    @Autowired
    TransactionsRepository transactionsRepository;

    @Autowired
    HttumConfigService httumConfigService;

    @Autowired
    HttumTransactionProcessor httumTransactionProcessor;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    DynamicAnalyticsRepository dynamicAnalyticsRepository;

    /**
     * Updated prepareHttum method using new configuration system
     * Defaults to MAIN category and auto-detects source type
     */
    public CreateTransactionParticularResponse prepareHttum(Transactions transaction) {
        HttumConfig.SourceAccountType sourceType = httumTransactionProcessor.determineSourceType(transaction);
        return prepareHttum(transaction, HttumConfig.TransactionCategory.MAIN, sourceType);
    }

    /**
     * Updated prepareHttum method with transaction category support
     * Auto-detects source type
     * @param transaction The transaction to process
     * @param category The transaction category (MAIN or CHARGE)
     * @return CreateTransactionParticularResponse with success/failure info
     */
    public CreateTransactionParticularResponse prepareHttum(
            Transactions transaction,
            HttumConfig.TransactionCategory category) {
        HttumConfig.SourceAccountType sourceType = httumTransactionProcessor.determineSourceType(transaction);
        return prepareHttum(transaction, category, sourceType);
    }

    /**
     * Full prepareHttum method with explicit category and source type
     * @param transaction The transaction to process
     * @param category The transaction category (MAIN or CHARGE)
     * @param sourceType The source type (CORE or DESTINATION)
     * @return CreateTransactionParticularResponse with success/failure info
     */
    public CreateTransactionParticularResponse prepareHttum(
            Transactions transaction,
            HttumConfig.TransactionCategory category,
            HttumConfig.SourceAccountType sourceType) {

        CreateTransactionParticularResponse response = new CreateTransactionParticularResponse();

        try {
            // Validate transaction has GL Maintenance
            if (transaction.getGlMaintenance() == null) {
                log.error("Transaction {} has no GL Maintenance linked", transaction.getId());
                response.setSuccess(false);
                response.setMessage("Transaction has no GL Maintenance linked");
                return response;
            }

            log.info("Processing transaction {} as {} {} category",
                    transaction.getId(), sourceType, category);

            // Use the new transaction processor to create header and particulars
            TransactionHeader transactionHeader = httumTransactionProcessor.processTransaction(
                    transaction, category, sourceType);

            // Save the transaction header (cascades to particulars)
            TransactionHeader savedHeader = transactionHeaderRepo.save(transactionHeader);

            // Build response from the processed transaction
            response.setSuccess(true);
            response.setMessage(String.format("HTTUM prepared successfully using configuration for %s %s transaction",
                    sourceType, category));
            response.setAmount(transaction.getTranAmount());
            response.setSource(transaction.getSource().toString());
            response.setTranDate(convertToLocalDate(transaction.getTranDate()));
            response.setValueDate(convertToLocalDate(transaction.getValueDate()));
            response.setReference(transaction.getRefNum());

            // Get first debit and credit for backward compatibility
            List<TransactionParticular> particulars = savedHeader.getParticulars();
            if (particulars != null && !particulars.isEmpty()) {
                TransactionParticular firstDebit = particulars.stream()
                        .filter(p -> "D".equals(p.getTranType()))
                        .findFirst()
                        .orElse(null);

                TransactionParticular firstCredit = particulars.stream()
                        .filter(p -> "C".equals(p.getTranType()))
                        .findFirst()
                        .orElse(null);

                if (firstDebit != null) {
                    response.setDebitAccount(firstDebit.getForAcid());
                    response.setNarration(firstDebit.getNarration());
                }

                if (firstCredit != null) {
                    response.setCreditAccount(firstCredit.getForAcid());
                }
            }

            log.info("HTTUM prepared for transaction {} as {} {} with {} GL entries",
                    transaction.getId(), sourceType, category, particulars != null ? particulars.size() : 0);

        } catch (IllegalStateException e) {
            log.error("Configuration error for transaction {} with category {} and source {}: {}",
                    transaction.getId(), category, sourceType, e.getMessage());
            response.setSuccess(false);
            response.setMessage("Configuration error: " + e.getMessage());

        } catch (Exception e) {
            log.error("Error preparing HTTUM for transaction {} with category {} and source {}: {}",
                    transaction.getId(), category, sourceType, e.getMessage(), e);
            response.setSuccess(false);
            response.setMessage("Error preparing HTTUM: " + e.getMessage());
        }

        return response;
    }

    /**
     * Determine transaction category based on status field
     * If status is "CHARGE", use CHARGE category, otherwise use MAIN
     */
    private HttumConfig.TransactionCategory determineTransactionCategory(Transactions transaction) {
        if (transaction.getStatus() != null &&
                transaction.getStatus().equalsIgnoreCase("CHARGE")) {
            log.info("Transaction {} identified as CHARGE based on status", transaction.getId());
            return HttumConfig.TransactionCategory.CHARGE;
        }
        log.info("Transaction {} identified as MAIN (status: {})",
                transaction.getId(), transaction.getStatus());
        return HttumConfig.TransactionCategory.MAIN;
    }

    private LocalDate convertToLocalDate(Object date) {
        if (date == null) return null;

        if (date instanceof LocalDate localDate) {
            return localDate;
        }

        if (date instanceof java.sql.Date sqlDate) {
            return sqlDate.toLocalDate();
        }

        if (date instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant()
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate();
        }

        if (date instanceof java.util.Date utilDate) {
            return utilDate.toInstant()
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate();
        }

        throw new IllegalArgumentException(
                "Unsupported date type: " + date.getClass()
        );
    }

    private String getUserEmail() {
        try {
            return ((UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getUsername();
        } catch (Exception e) {
            return "anonymous";
        }
    }

    public static String trimTo30Characters(String input) {
        if (input == null) {
            return null;
        }
        String cleaned = input.trim();
        cleaned = cleaned.replaceAll("[^a-zA-Z0-9 ]", "");
        if (cleaned.length() > 26) {
            cleaned = cleaned.substring(0, 26);
        }
        return cleaned;
    }

    // Continuing HttumService.java - Part 2

    public EntityResponseHttum searchHttm(int page, int size, String status, String reconName, String searchString) {
        EntityResponseHttum res = new EntityResponseHttum<>();
        try {
            Map<String, Object> response = new HashMap<>();
            List<TransactionHeader> products;
            Pageable paging = PageRequest.of(page, size);
            Page<TransactionHeader> pageTuts = transactionHeaderRepo.searchByReconTypeAndStatus(paging, status, reconName, searchString);
            products = pageTuts.getContent();
            response.put("data", products);
            response.put("currentPage", pageTuts.getNumber());
            response.put("totalItems", pageTuts.getTotalElements());
            response.put("totalPages", pageTuts.getTotalPages());
            if (products.size() > 0) {
                res.setStatusCode(HttpStatus.FOUND.value());
                res.setMessage(HttpStatus.FOUND.getReasonPhrase());
                res.setEntity(response);
            } else {
                res.setStatusCode(HttpStatus.NOT_FOUND.value());
                res.setMessage(HttpStatus.NOT_FOUND.getReasonPhrase());
                res.setEntity(null);
            }

        } catch (Exception e) {
            res.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            res.setMessage(e.getLocalizedMessage());
            log.error("Caught Exception :: " + e);
        }
        return res;
    }

    public EntityResponseHttum verifyExceptions(List<Long> exceptions) {
        try {
            EntityResponseHttum response = new EntityResponseHttum<>();
            List<Transactions> verifiedExceptions = new ArrayList<>();

            if (!exceptions.isEmpty()) {
                for (Long exception : exceptions) {
                    Optional<Transactions> optionalSSDRecon = transactionsRepository.findById(exception);

                    if (optionalSSDRecon.isPresent()) {
                        Transactions updateTo = optionalSSDRecon.get();

                        if (updateTo.getTranParticular().trim().isEmpty()) {
                            response.setMessage("Exception " + exception + " cannot be posted because Details are empty");
                            response.setStatusCode(HttpStatus.BAD_REQUEST.value());
                            return response;
                        }

                        if (updateTo.getVerifiedForPosting().equalsIgnoreCase("N")) {
                            response.setMessage("Exception " + exception + " has not been marked for posting");
                            response.setStatusCode(HttpStatus.BAD_REQUEST.value());
                            return response;
                        }

                        String initiatorEmail = updateTo.getCreatedBy();
                        String userEmail;
                        try {
                            userEmail = ((UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getUsername();
                        } catch (Exception e) {
                            userEmail = "anonymous";
                        }

                        if (userEmail != null && userEmail.equalsIgnoreCase(initiatorEmail)) {
                            response.setMessage("You can not verify your own work");
                            response.setStatusCode(HttpStatus.BAD_REQUEST.value());
                            return response;
                        }

                        updateTo.setPostedFlag("Y");
                        updateTo.setPostedComent("posted");
                        updateTo.setVerifiedBy(userEmail);

                        HttumConfig.TransactionCategory category = determineTransactionCategory(updateTo);
                        HttumConfig.SourceAccountType sourceType = httumTransactionProcessor.determineSourceType(updateTo);

                        log.info("Transaction {} has status: {} and source: {} - Processing as {} {}",
                                updateTo.getId(), updateTo.getStatus(), updateTo.getSource(), sourceType, category);

                        CreateTransactionParticularResponse update = prepareHttum(updateTo, category, sourceType);

                        if (!update.isSuccess()) {
                            response.setMessage(update.getMessage());
                            response.setStatusCode(HttpStatus.BAD_REQUEST.value());
                            return response;
                        }

                        verifiedExceptions.add(updateTo);

                    } else {
                        response.setMessage("Exception With Id " + exception + " Not Found!");
                        response.setStatusCode(HttpStatus.NOT_FOUND.value());
                        return response;
                    }
                }

                transactionsRepository.saveAll(verifiedExceptions);
                System.out.println("verified exceptions" + verifiedExceptions);

                response.setMessage("Exception pushed Successfully for Posting");
                response.setStatusCode(HttpStatus.OK.value());
                response.setEntity(null);

                List<Long> ids = verifiedExceptions.stream()
                        .map(Transactions::getId)
                        .collect(Collectors.toList());

            } else {
                response.setMessage("List Of Exceptions To Be Verified Cannot Be Empty!");
                List<Long> ids = verifiedExceptions.stream()
                        .map(Transactions::getId)
                        .collect(Collectors.toList());
                response.setStatusCode(HttpStatus.BAD_REQUEST.value());
            }

            return response;
        } catch (Exception e) {
            log.info("Error {}", e.getMessage());
            e.printStackTrace();
            return null;
        }
    }

    public EntityResponseHttum markForVerification(List<Long> exceptions) {
        try {
            EntityResponseHttum response = new EntityResponseHttum<>();
            List<Transactions> verifiedExceptions = new ArrayList<>();

            if (!exceptions.isEmpty()) {
                for (Long exception : exceptions) {
                    Optional<Transactions> optionalSSDRecon = transactionsRepository.findById(exception);
                    if (optionalSSDRecon.isPresent()) {
                        Transactions updateTo = optionalSSDRecon.get();
                        if (updateTo.getPostedComent() != null && updateTo.getPostedComent().equalsIgnoreCase("posted")) {
                            response.setMessage("Exception/Charge " + exception + " has already been posted");
                            response.setStatusCode(HttpStatus.BAD_REQUEST.value());
                            return response;
                        }

                        String userEmail;
                        try {
                            userEmail = ((UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getUsername();
                        } catch (Exception e) {
                            userEmail = "anonymous";
                        }

                        if (updateTo.getVerifiedForPosting().equals("N")) {
                            updateTo.setVerifiedForPosting("Y");
                            updateTo.setPostedComent("pending");
                            updateTo.setMarkedBy(userEmail);
                            verifiedExceptions.add(updateTo);
                        } else if (updateTo.getVerifiedForPosting().equals("Y")) {
                            updateTo.setPostedComent("N");
                            updateTo.setPostedComent(null);
                            updateTo.setMarkedBy(null);
                            verifiedExceptions.add(updateTo);
                        }

                    } else {
                        response.setMessage("Exception With Id " + exception + " Not Found!");
                        response.setStatusCode(HttpStatus.NOT_FOUND.value());
                        return response;
                    }
                }

                transactionsRepository.saveAll(verifiedExceptions);
                response.setMessage("Exceptions Marked Successfully For posting");
                response.setStatusCode(HttpStatus.OK.value());
                response.setEntity(null);

                List<Long> ids = verifiedExceptions.stream()
                        .map(Transactions::getId)
                        .collect(Collectors.toList());

            } else {
                response.setMessage("List Of Exceptions To Be Verified Cannot Be Empty!");
                List<Long> ids = verifiedExceptions.stream()
                        .map(Transactions::getId)
                        .collect(Collectors.toList());
                response.setStatusCode(HttpStatus.BAD_REQUEST.value());
            }

            return response;
        } catch (Exception e) {
            log.info("Error {}", e.getMessage());
            e.printStackTrace();
            return null;
        }
    }

    public List<Object[]> getTransactionRowsForExcel(String reconType, String status, Date date) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        String formattedDate = sdf.format(date);

        if (status.equalsIgnoreCase("pending") || status.equalsIgnoreCase("verified")) {
            List<TransactionParticular> transactions = transactionParticularRepo.findPendingTransactionsVerified(reconType, status, formattedDate);
            System.out.println("Transactions for " + reconType + "   :" + transactions.size());
            SimpleDateFormat dateFormat = new SimpleDateFormat("dd-MM-yyyy");
            String currentDate = dateFormat.format(new Date());

            return transactions.stream().map(tran -> {
                String accountNo = Objects.toString(tran.getForAcid(), "");
                String branch = Objects.toString(tran.getSolId(), "");
                String currency = Objects.toString(tran.getAccCurrency(), "");
                String tranType = Objects.toString(tran.getTranType(), "");
                BigDecimal amount = tran.getAmount();
                String narration = Objects.toString(tran.getNarration(), "");
                String valueDate = Objects.toString(currentDate, "");
                String copyTextAreaFormula = "FORMULA";

                return new Object[]{
                        accountNo.isEmpty() ? "" : accountNo,
                        branch.isEmpty() ? "" : branch,
                        currency,
                        tranType,
                        amount,
                        narration,
                        valueDate,
                        copyTextAreaFormula
                };
            }).collect(Collectors.toList());

        } else {
            List<TransactionParticular> transactions = transactionParticularRepo.findPendingTransactions(reconType, status, formattedDate);
            System.out.println("Transactions for " + reconType + "   :" + transactions.size());
            SimpleDateFormat dateFormat = new SimpleDateFormat("dd-MM-yyyy");
            String currentDate = dateFormat.format(new Date());

            return transactions.stream().map(tran -> {
                String accountNo = Objects.toString(tran.getForAcid(), "");
                String branch = Objects.toString(tran.getSolId(), "");
                String currency = Objects.toString(tran.getAccCurrency(), "");
                String tranType = Objects.toString(tran.getTranType(), "");
                BigDecimal amount = tran.getAmount();
                String narration = Objects.toString(tran.getNarration(), "");
                String valueDate = Objects.toString(currentDate, "");
                String copyTextAreaFormula = "FORMULA";

                return new Object[]{
                        accountNo.isEmpty() ? "" : accountNo,
                        branch.isEmpty() ? "" : branch,
                        currency,
                        tranType,
                        amount,
                        narration,
                        valueDate,
                        copyTextAreaFormula
                };
            }).collect(Collectors.toList());
        }
    }

    public EntityResponse getTransactionsByStatus(Date date, Long moduleId,String verifiedFlag, Pageable pageable) {
        EntityResponse response = new EntityResponse();
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
            String dateStr = sdf.format(date);

            List<Long> glMaintenanceIds = getGlMaintenanceIds(dateStr, moduleId);

            if (glMaintenanceIds.isEmpty()) {
                response.setStatusCode(HttpStatus.NOT_FOUND.value());
                response.setMessage("No data found for the given date and module");
                return response;
            }

            Page<Transactions> transactions = dynamicAnalyticsRepository
                    .findPendingExceptions(dateStr, glMaintenanceIds,verifiedFlag, pageable);

            List<TransactionDTO> dtoList = transactions.getContent().stream()
                    .map(this::convertToDTO)
                    .collect(Collectors.toList());

            Map<String, Object> result = new HashMap<>();
            result.put("content", dtoList);
            result.put("totalElements", transactions.getTotalElements());
            result.put("totalPages", transactions.getTotalPages());
            result.put("currentPage", transactions.getNumber());
            result.put("size", transactions.getSize());

            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(result);
            response.setMessage("Transactions retrieved successfully");

        } catch (Exception e) {
            log.error("Error getting transactions: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    private TransactionDTO convertToDTO(Transactions transaction) {
        return TransactionDTO.builder()
                .id(transaction.getId())
                .rrn(transaction.getRrn())
                .solId(transaction.getSolId())
                .customerAccount(transaction.getCustomerAccount())
                .tranId(transaction.getTranId())
                .branch(transaction.getBranch())
                .tranDate(transaction.getTranDate())
                .valueDate(transaction.getValueDate())
                .commissionAmount(transaction.getCommissionAmount())
                .fxAmount(transaction.getFxAmount())
                .agentCode(transaction.getAgentCode())
                .refNum(transaction.getRefNum())
                .tranRemarks(transaction.getTranRemarks())
                .tranParticular(transaction.getTranParticular())
                .tranParticular2(transaction.getTranParticular2())
                .tranType(transaction.getTranType())
                .tranAmount(transaction.getTranAmount())
                .totalAmount(transaction.getTotalAmount())
                .feeAmount(transaction.getFeeAmount())
                .refCurrency(transaction.getRefCurrency())
                .accountCurrency(transaction.getAccountCurrency())
                .transactionCurrency(transaction.getTransactionCurrency())
                .rate(transaction.getRate())
                .channel(transaction.getChannel())
                .invoiceId(transaction.getInvoiceId())
                .consumerId(transaction.getConsumerId())
                .tranEventCode(transaction.getTranEventCode())
                .paymentTrackingId(transaction.getPaymentTrackingId())
                .tranStatus(transaction.getTranStatus())
                .statementAccount(transaction.getStatementAccount())
                .glAccount(transaction.getGlAccount())
                .phoneNumber(transaction.getPhoneNumber())
                .cardNumber(transaction.getCardNumber())
                .reconDate(transaction.getReconDate())
                .matchDate(transaction.getMatchDate())
                .processedDate(transaction.getProcessedDate())
                .source(transaction.getSource() != null ? transaction.getSource().toString() : null)
                .status(transaction.getStatus())
                .isVerified(transaction.getIsVerified())
                .description(transaction.getDescription())
                .exceptionReason(transaction.getExceptionReason())
                .glMaintenanceId(transaction.getGlMaintenance() != null ? transaction.getGlMaintenance().getId() : null)
                .glName(transaction.getGlMaintenance() != null ? transaction.getGlMaintenance().getGlName() : null)
                .glNumber(transaction.getGlMaintenance() != null ? transaction.getGlMaintenance().getGlNumber() : null)
                .createdAt(transaction.getCreatedAt())
                .updatedAt(transaction.getUpdatedAt())
                .createdBy(transaction.getCreatedBy())
                .updatedBy(transaction.getUpdatedBy())
                .ageInDays(transaction.getAgeInDays())
                .build();
    }

    private List<Long> getGlMaintenanceIds(String reconDate, Long moduleId) {
        String sql = """
            SELECT DISTINCT t.gl_maintenance_id
            FROM transactions t
            INNER JOIN gl_maintenance gm ON t.gl_maintenance_id = gm.id
            WHERE t.recon_date <= :reconDate
            AND  t.posted_flag ="N"
            AND gm.module_type_id = :moduleId
            """;

        Query query = entityManager.createNativeQuery(sql);
        query.setParameter("reconDate", reconDate);
        query.setParameter("moduleId", moduleId);

        List<Number> results = query.getResultList();
        return results.stream()
                .map(Number::longValue)
                .collect(Collectors.toList());
    }
}