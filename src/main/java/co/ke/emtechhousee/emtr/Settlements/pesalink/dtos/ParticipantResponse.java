package co.ke.emtechhousee.emtr.Settlements.pesalink.dtos;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class ParticipantResponse {
    private final String picCode;
    private final String participantName;
    private final List<ReviewRow> rows;
    private final ReviewSummary summary;
    private final String warning;
}