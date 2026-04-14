package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import jakarta.persistence.Embeddable;

import java.util.Date;

@Embeddable
public record OutstandingTracker(
        String status,
        Date reconDate,

        Long sessionId
) {
}
