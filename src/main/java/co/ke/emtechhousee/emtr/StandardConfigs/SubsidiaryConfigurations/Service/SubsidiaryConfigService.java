package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.DTOs.SubsidiaryRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.SubsidiaryConfig;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import org.springdoc.api.OpenApiResourceNotFoundException;
import org.springframework.data.domain.Page;

import java.util.Map;

public interface SubsidiaryConfigService {
    void create(SubsidiaryRequestDTO dto) throws DuplicateKeyException;
    Map<String, String> update(Long id, SubsidiaryRequestDTO dto) throws ApiException;
    Map<String, String> softDelete(Long id) throws ApiException;
    SubsidiaryConfig findById(Long id) throws ApiException;
    Page<SubsidiaryConfig> findAll(int page, int size, String sortField, String sortDirection) throws ApiException;
}
