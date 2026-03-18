package co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.services;

import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.dto.RatesConfigDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface RatesConfigService {

    RatesConfigDTO createRatesConfig(RatesConfigDTO dto);

    RatesConfigDTO updateRatesConfig(Long id, RatesConfigDTO dto);

    RatesConfigDTO getById(Long id);

    Page<RatesConfigDTO> getAllPaginated(Pageable pageable);

    Page<RatesConfigDTO> search(String keyword, Pageable pageable);

    void delete(Long id);
}