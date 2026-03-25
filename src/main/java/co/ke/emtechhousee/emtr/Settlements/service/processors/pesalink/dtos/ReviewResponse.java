package co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.dtos;


import lombok.Builder;
import lombok.Data;
import org.springframework.data.domain.Page;
import java.math.BigDecimal;

@Data
@Builder
public class ReviewResponse {
    private Page<ReviewRow> page;
    private BigDecimal totalCredits;
    private BigDecimal totalDebits;
    private BigDecimal netSettlement;
}
