package co.ke.emtechhousee.emtr.Utils.ReconMgt.Runners;

import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StaleReconMgtRunner implements CommandLineRunner {

    private final ReconMgtService reconMgtService;

    @Override
    public void run(String... args) throws Exception {
        // Runs automatically every time the application starts
        reconMgtService.failStaleInProgressRuns();
    }
}
