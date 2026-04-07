package co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto;

import co.ke.emtechhousee.emtr.Settlements.shared.dto.ImtSettleRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Slf4j
//@Component
public class IMTReaderRunner implements CommandLineRunner {

    /** Base output directory for all generated Excel reports. */
    private static final String REPORT_DIR = "/home/jamesmn/resource/bin/resources/reports/";

    @Value("${server.port:3324}")
    private int serverPort;

    @Override
    public void run(String... args) throws Exception {
        RestTemplate restTemplate = new RestTemplate();
        String base = "http://localhost:" + serverPort + "/api/v1/imt/settle";

        // ── MoneyGram settlement ──────────────────────────────────────────────
        try {
            String mgResult = restTemplate.postForObject(
                    base + "/moneygram",
                    new ImtSettleRequest(6L, "2026-03-09", REPORT_DIR),
                    String.class);
            log.info("[IMTReaderRunner] MG response: {}", mgResult);
        } catch (Exception e) {
            log.error("[IMTReaderRunner] MG settlement failed: {}", e.getMessage(), e);
        }

        // ── Western Union settlement ──────────────────────────────────────────
        try {
            String wuResult = restTemplate.postForObject(
                    base + "/western-union",
                    new ImtSettleRequest(7L, "2026-03-10", REPORT_DIR),
                    String.class);
            log.info("[IMTReaderRunner] WU response: {}", wuResult);
        } catch (Exception e) {
            log.error("[IMTReaderRunner] WU settlement failed: {}", e.getMessage(), e);
        }
    }
}

