package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service;

import co.ke.emtechhousee.emtr.CustomerExceptions.GenericException;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.DTOs.SubsidiaryRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.SubsidiaryConfig;

import java.math.BigInteger;
import java.util.List;

public interface SubsidiaryConfigService {
    void create(SubsidiaryRequestDTO dto) throws GenericException;
    SubsidiaryConfig update(Long id, SubsidiaryRequestDTO dto) throws GenericException;
    void softDelete(Long id) throws GenericException;
    SubsidiaryConfig findById(Long id) throws GenericException;
    List<SubsidiaryConfig> findAll();
}
