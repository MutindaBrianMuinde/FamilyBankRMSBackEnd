package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service;

import co.ke.emtechhousee.emtr.exceptions.custom.GenericException;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.DTOs.SubsidiaryRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.SubsidiaryConfig;
import org.springframework.data.domain.Page;

import java.util.List;
import java.util.Map;

public interface SubsidiaryConfigService {
    void create(SubsidiaryRequestDTO dto) throws GenericException;
    Map<String, String> update(Long id, SubsidiaryRequestDTO dto) throws GenericException;
    Map<String, String> softDelete(Long id) throws GenericException;
    SubsidiaryConfig findById(Long id) throws GenericException;
    Page<SubsidiaryConfig> findAll(int page, int size, String sortField, String sortDirection) throws GenericException;
}
