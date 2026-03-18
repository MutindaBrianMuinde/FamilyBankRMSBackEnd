package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SerialService {

    private static final String SESSION_1430 = "1430";
    private static final String SESSION_0830 = "0830";
    private static final long TIME_WINDOW_SECONDS = 30;
    private static final int MIN_GROUP_SIZE = 2;
    private static final int INVALID_SEQUENCE_ID_VALUE = Integer.MAX_VALUE;
    private static final int SEQUENCE_ID_DIFFERENCE_THRESHOLD = 10;

    public String findSerialNumber(List<Transactions> records, Date reconDate, ModuleSession session) {
        log.info("{} records passed for serial finding for date {} and session {}", records.size(), reconDate, session);

        if (records.isEmpty()) {
            return  null;
        }

        List<RecordWithGroup> recordsWithGroups = new ArrayList<>();
        int currentGroup = 1;
        recordsWithGroups.add(new RecordWithGroup(records.getFirst(), currentGroup));

        for (int i = 1; i < records.size(); i++) {
            Transactions prev = records.get(i - 1);
            Transactions curr = records.get(i);

            try {
                int prevSequenceNumber = prev.getSequenceNumber();
                int currSequenceNumber = curr.getSequenceNumber();

                if (currSequenceNumber != prevSequenceNumber + 1) {
                    currentGroup++;
                }
                recordsWithGroups.add(new RecordWithGroup(curr, currentGroup));
            } catch (NumberFormatException e) {
                log.warn("Invalid sequence number format : prev = {}, curr = {}", prev.getSequenceNumber(), curr.getSequenceNumber());
                currentGroup++;
                recordsWithGroups.add(new RecordWithGroup(curr, currentGroup));
            }
        }

        LocalDateTime targetTime = null;
        if(SESSION_1430.equals(session.getSessionName())) {
            targetTime = LocalDateTime.of(reconDate.toInstant().atZone(ZoneId.of("Africa/Nairobi")).toLocalDate(),
                    LocalDateTime.of(2026, 1, 1, 14, 0,0).toLocalTime());
        } else if (SESSION_0830.equals(session.getSessionName())) {
            targetTime = LocalDateTime.of(reconDate.toInstant().atZone(ZoneId.of("Africa/Nairobi")).toLocalDate(),
                    LocalDateTime.of(2026, 1, 1, 8, 0, 0).toLocalTime());
        }
        LocalDateTime startTime = targetTime != null ? targetTime.minusSeconds(TIME_WINDOW_SECONDS) : null;
        LocalDateTime endTime = targetTime != null ? targetTime.plusSeconds(TIME_WINDOW_SECONDS) : null;

        Optional<Integer> firstValidGroup = recordsWithGroups.stream()
                .collect(Collectors.groupingBy(
                        RecordWithGroup::getGroup,
                        Collectors.counting()))
                .entrySet().stream()
                .filter(entry -> entry.getValue() >= MIN_GROUP_SIZE)
                .filter(entry -> recordsWithGroups.stream()
                        .filter(rwg -> rwg.getGroup() == entry.getKey())
                        .allMatch(rwg -> {
                            try {
                                int sequenceId = rwg.getRecord().getSequenceNumber();
                                return sequenceId >= 100;
                            } catch (NumberFormatException n) {
                                return false;
                            }
                        }))
                .filter(entry -> {
                    Optional<RecordWithGroup> minSequenceId = recordsWithGroups.stream()
                            .filter(rwg -> rwg.getGroup() == entry.getKey())
                            .min(Comparator.comparing(rwg -> {
                                try {
                                    return rwg.getRecord().getSequenceNumber();
                                } catch (NumberFormatException e) {
                                    return INVALID_SEQUENCE_ID_VALUE;
                                }
                            }));

                    return minSequenceId.isPresent() && startTime != null && endTime != null &&
                            minSequenceId.map(rwg -> {
                                LocalDateTime tranTime = rwg.getRecord().getColumnR().toInstant(ZoneOffset.ofHours(3))
                                        .atZone(ZoneId.of("Africa/Nairobi"))
                                        .toLocalDateTime();
                                return !tranTime.isBefore(startTime) && !tranTime.isAfter(endTime);
                            }).orElse(false);
                })
                .map(Map.Entry::getKey)
                .min(Integer::compareTo);
        if (firstValidGroup.isEmpty()) {
            log.info("No group with at least {} records found", MIN_GROUP_SIZE);
            return null;
        }

        int targetGroup = firstValidGroup.get();
        Optional<RecordWithGroup> sequentialResult = recordsWithGroups.stream()
                .filter(rwg -> rwg.getGroup() == targetGroup)
                .min(Comparator.comparing(rwg -> {
                    try {
                        return rwg.getRecord().getSequenceNumber();
                    } catch (NumberFormatException n) {
                        return INVALID_SEQUENCE_ID_VALUE;
                    }
                }));
        if (sequentialResult.isEmpty()) {
            log.error("No record found in target group {}", targetGroup);
            return null;
        }

        Transactions t = sequentialResult.get().getRecord();
        String sequentialTranId = t.getTranId();
        int sequentialSequenceId;
        try {
            sequentialSequenceId = t.getSequenceNumber();
        } catch (NumberFormatException e) {
            log.warn("Invalid finacleId for sequential result: {}", t.getSequenceNumber());
            sequentialSequenceId = INVALID_SEQUENCE_ID_VALUE;
        }

        if (SESSION_1430.equals(session.getSessionName())) {
            targetTime = LocalDateTime.of(
                    reconDate.toInstant().atZone(ZoneId.of("Africa/Nairobi")).toLocalDate(),
                    LocalDateTime.of(2026, 1, 1, 14, 0, 0).toLocalTime()
            );
        } else if (SESSION_0830.equals(session.getSessionName())) {
            targetTime = LocalDateTime.of(
                    reconDate.toInstant().atZone(ZoneId.of("Africa/Nairobi")).toLocalDate(),
                    LocalDateTime.of(2026, 1, 1, 8, 0, 0).toLocalTime()
            );
        }

        if (targetTime != null) {
            int finalSequentialSequenceId = sequentialSequenceId;
            Optional<Transactions> timePreferredRecord = records.stream()
                    .filter(record -> record.getSequenceNumber() < t.getSequenceNumber())
                    .filter(record -> {
                        LocalDateTime tranTime = record.getColumnR().toInstant(ZoneOffset.ofHours(3))
                                .atZone(ZoneId.of("Africa/Nairobi"))
                                .toLocalDateTime();
                        return !tranTime.isBefore(startTime) && !tranTime.isAfter(endTime);
                    })
                    .filter(record -> {
                        try {
                            int sequenceId = record.getSequenceNumber();
                            return Math.abs(sequenceId - finalSequentialSequenceId) <= SEQUENCE_ID_DIFFERENCE_THRESHOLD;
                        } catch (NumberFormatException e) {
                            return false;
                        }
                    })
                    .min(Comparator.comparing(record -> {
                        try {
                            return record.getSequenceNumber();
                        } catch (NumberFormatException n) {
                            return INVALID_SEQUENCE_ID_VALUE;
                        }
                    }));
            if (timePreferredRecord.isPresent()) {
                return timePreferredRecord.get().getTranId();
            } else {
                log.info("No time-preferred record found within {} to {} with for session {}",
                        startTime, endTime, session);
            }
        }
        return sequentialTranId;
    }

    private static class RecordWithGroup {
        private final Transactions record;
        private final int group;

        public RecordWithGroup(Transactions record, int group) {
            this.record = record;
            this.group = group;
        }

        public Transactions getRecord() {
            return record;
        }

        public int getGroup() {
            return group;
        }
    }


}