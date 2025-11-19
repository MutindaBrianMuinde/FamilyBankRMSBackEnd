package co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Runners;

import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Service.TransactionColumnDiscoveryService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ColumnPopulatorRunner implements CommandLineRunner {

    private final TransactionColumnDiscoveryService discoveryService;

    @Override
    public void run(String... args) throws Exception {
        // This runs automatically every time the application starts
        discoveryService.scanAndPopulateColumns();
    }
}