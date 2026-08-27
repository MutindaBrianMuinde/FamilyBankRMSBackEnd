package co.ke.emtechhousee.emtr.Utils.Httum;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.TransactionDetailDto;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.TransactionHeader;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.TransactionParticular;
import co.ke.emtechhousee.emtr.Utils.Httum.Repo.TransactionHeaderRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.globaldraft.*;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.jpos.iso.ISOChannel;
import org.jpos.iso.ISOException;
import org.jpos.iso.ISOMsg;
import org.jpos.iso.channel.ASCIIChannel;
import org.jpos.iso.packager.GenericPackager;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.ParseException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Random;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransactionService {

    private final TransactionHeaderRepo transactionHeaderRepo;

    private final AuditTrailProvider audit;

    private final ReconMgtRepo reconMgtRepo;
    private final TransactionsRepository transactionsRepository;
    private final DraftsService draftsService;
    private final DraftsRepository draftsRepository;

    @Value("${fin.host}")
    private String host;

    @Value("${fin.port}")
    private String port;

    public List<TransactionResponse> processBulkTransactionRecords(List<TransactionHeader> transactionHeaders) throws ParseException {
        List<TransactionResponse> response = new ArrayList<>();
        List<TransactionHeader> httumheaders = new ArrayList<>();

        for (TransactionHeader transactionHeader : transactionHeaders) {
            TransactionResponse res;

            List<TransactionParticular> transactionParticulars = transactionHeader.getParticulars();
            System.out.println(transactionParticulars);
            System.out.println(transactionHeader.getRrn());

            res = postTransactionToCore(transactionParticulars, transactionHeader.getRrn(), transactionHeader.getBankId());

            if (Objects.equals(res.getStatus(), "SUCCESS")) {

                transactionHeader.setStatus("Posted");
                transactionHeader.setTranId(res.getTranId());

                String dateString = res.getTranDate();
                // Define possible date formatters
                DateTimeFormatter[] formatters = {
                        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS"), // e.g., 2025-03-20T12:34:56.789
                        DateTimeFormatter.ofPattern("yyyyMMdd"),                  // e.g., 20250320
                        DateTimeFormatter.ofPattern("yyyy-MM-dd")                 // e.g., 2025-03-20
                };

                Date date = null;
                for (DateTimeFormatter formatter : formatters) {
                    try {
                        // Parse as LocalDateTime or LocalDate depending on the format
                        if (dateString.contains("T")) {
                            LocalDateTime localDateTime = LocalDateTime.parse(dateString, formatter);
                            date = java.sql.Timestamp.valueOf(localDateTime); // Convert to legacy Date
                        } else {
                            LocalDate localDate = LocalDate.parse(dateString, formatter);
                            date = java.sql.Date.valueOf(localDate); // Convert to legacy Date
                        }
                        break; // Exit loop if parsing succeeds
                    } catch (DateTimeParseException e) {
                        // Continue to try next formatter
                    }
                }

                if (date != null) {
                    transactionHeader.setTranDate(date);
                } else {
                    System.err.println("Failed to parse date: " + dateString);
                }

            } else {

                transactionHeader.setStatus("Failed");
                transactionHeader.setErrorCode(res.getErrorCode());
                transactionHeader.setErrorDescription(res.getDescription());
            }

            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            System.out.println(authentication.getPrincipal());

            transactionHeader.setPostedDate(new Date());

            httumheaders.add(transactionHeader);

            response.add(res);
        }

        (new Thread(() -> transactionHeaderRepo.saveAll(httumheaders))).start();

        return response;
    }

    private ISOChannel channel;

    public TransactionResponse postTransactionToCore(List<TransactionParticular> particulars, String rrn, String bankId) throws ParseException {
        if (particulars.isEmpty()) {
            throw new IllegalArgumentException("At least one particular is required");
        }

        TransactionResponse tr = new TransactionResponse();
        String date = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").format(LocalDateTime.now());
        String transDate = DateTimeFormatter.ofPattern("yyyyMMdd").format(LocalDateTime.now());


        BigDecimal totalAmount = particulars.stream()
                .findFirst()
                .map(TransactionParticular::getAmount)
                .orElse(BigDecimal.valueOf(0.0));
        BigDecimal amountInCents = totalAmount.multiply(BigDecimal.valueOf(100));


        ISOChannel channel = null;
        try (InputStream inputStream = new ClassPathResource("basic_vcb.xml").getInputStream()) {
            GenericPackager packager = new GenericPackager(inputStream);
            channel = new ASCIIChannel(host, Integer.parseInt(port), packager);
            channel.connect();
            log.info("Connected to Finacle at {}:{}", host, port);

            Random randomGenerator = new Random();
            String stan = String.format("%06d", randomGenerator.nextInt(1000000));

            ISOMsg m = new ISOMsg();
            m.setMTI("1200");
            m.set(2, rrn);
            m.set(3, "400000");
            m.set(4, String.format("%016d", amountInCents.longValueExact()));
            m.set(11, stan);
            m.set(12, date);
            m.set(17, transDate);
            m.set(15, transDate);
            m.set(24, "200");
            m.set(32, bankId);
            m.set(43, particulars.get(0).getNarration().length() > 99
                    ? particulars.get(0).getNarration().substring(0, 99)
                    : particulars.get(0).getNarration());
            m.set(49, "KES");
            m.set(123, "CMN");

            String settlementSol = "001";

            for (TransactionParticular particular : particulars) {
                String formattedValue = String.format("54              %s  %s", settlementSol, particular.getForAcid());

                if ("D".equalsIgnoreCase(particular.getTranType())) {
                    m.set(102, formattedValue);
                } else if ("C".equalsIgnoreCase(particular.getTranType())) {
                    m.set(103, formattedValue);
                }
            }

            m.dump(System.out, "Outgoing ISO 8583 Message: ");
            channel.send(m);

            ISOMsg responseMsg = channel.receive();
            responseMsg.dump(System.out, "Incoming ISO 8583 Response: ");

            String responseCode = responseMsg.getString(39);
            tr.setDescription(stan);

            if ("000".equals(responseCode)) {
                log.info("Transaction Successful - Response Code: {}", responseCode);
                String tranId = responseMsg.getString(37);
                tr.setTranId(tranId);
                tr.setTranDate(transDate);
                tr.setStatus("SUCCESS");
                tr.setFinacleStatus("SUCCESS");
            } else {
                log.info("Transaction Failed - Response Code: {}", responseCode);
                tr.setErrorCode(responseCode);
                tr.setDescription("Transaction Failed: " + responseMsg.getString(44));
                tr.setStatus("FAILURE");
                tr.setFinacleStatus("FAILURE");
            }
        } catch (ISOException | IOException e) {
            log.error("Error processing transaction: {}", e.getMessage(), e);
            tr.setErrorCode("500");
            tr.setDescription("Internal Server Error: " + e.getMessage());
            tr.setStatus("FAILURE");
            tr.setFinacleStatus("FAILURE");
        } finally {
            if (channel != null && channel.isConnected()) {
                try {
                    channel.disconnect();
                    log.info("Disconnected from Finacle");
                } catch (IOException e) {
                    log.error("Error disconnecting: {}", e.getMessage());
                }
            }
        }

        return tr;
    }


    @Transactional
    public void approveTransactionUpdate(List<TransactionDetailDto> dtoList) {

        var transactionIds = dtoList.stream()
                .map(TransactionDetailDto::getId)
                .toList();

        var transactions = transactionsRepository.findAllById(transactionIds);

        var drafts =draftsRepository.findAllByEntityIdInAndUpdateRecordsType(transactionIds,
                UpdateRecordsType.TRANSACTIONS
        );

        var draftsByEntityId = drafts.stream()
                .collect(Collectors.toMap(
                        DraftTable::getEntityId,
                        Function.identity()
                ));

        transactions.forEach(transaction -> {

            var draft = draftsByEntityId.get(transaction.getId());

            if (draft != null) {
                transaction.setRrn(draft.getUpdatedData());
            }
        });

        transactionsRepository.saveAll(transactions);
    }
        public void initiateUpdateTrasactions(List<TransactionDetailDto> dtoList) {

            List<DraftRequest> draftRequests = dtoList.stream()
                    .map(dto -> new DraftRequest(
                            dto.getId(),
                            UpdateRecordsType.TRANSACTIONS,
                            dto.getRrn()
                    ))
                    .toList();

            draftsService.createDraft(draftRequests);
        }
}
