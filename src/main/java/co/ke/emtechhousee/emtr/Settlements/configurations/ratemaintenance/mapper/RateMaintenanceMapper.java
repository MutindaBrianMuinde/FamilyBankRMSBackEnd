package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.mapper;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.RateMaintenance;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto.RateMaintenanceRequest;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto.RateMaintenanceResponse;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto.RmRangesRequest;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto.RmRangesResponse;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.ranges.RmRanges;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class RateMaintenanceMapper {

    public RateMaintenance toEntity(RateMaintenanceRequest request, Subsidiary subsidiary, ModuleType moduleType) {
        RateMaintenance entity = new RateMaintenance();
        entity.setSubsidiary(subsidiary);
        entity.setModuleType(moduleType);
        entity.setRateCode(request.getRateCode());
        entity.setRangeType(request.getRangeType());
        
        List<RmRanges> ranges = new ArrayList<>();
        if (request.getRanges() != null) {
            for (RmRangesRequest rangeRequest : request.getRanges()) {
                RmRanges range = toRangeEntity(rangeRequest);
                range.setRateMaintenance(entity);
                ranges.add(range);
            }
        }
        entity.setRmRanges(ranges);
        
        return entity;
    }

    public void updateEntity(RateMaintenance entity, RateMaintenanceRequest request, Subsidiary subsidiary, ModuleType moduleType) {
        entity.setSubsidiary(subsidiary);
        entity.setModuleType(moduleType);
        entity.setRateCode(request.getRateCode());
        entity.setRangeType(request.getRangeType());
        
        // Clear existing ranges and add new ones
        entity.getRmRanges().clear();
        if (request.getRanges() != null) {
            for (RmRangesRequest rangeRequest : request.getRanges()) {
                RmRanges range = toRangeEntity(rangeRequest);
                entity.addRange(range);
            }
        }
    }

    public RateMaintenanceResponse toObject(RateMaintenance entity) {
        RateMaintenanceResponse response = new RateMaintenanceResponse();
        response.setId(entity.getId());
        response.setSubsidiaryId(entity.getSubsidiary().getId());
        response.setSubsidiaryName(entity.getSubsidiary().getSubsidiaryName());
        response.setModuleTypeId(entity.getModuleType().getId());
        response.setModuleTypeName(entity.getModuleType().getModuleName());
        response.setRateCode(entity.getRateCode());
        response.setRangeType(entity.getRangeType());
        response.setStatus(entity.getStatus());
        
        if (entity.getRmRanges() != null) {
            List<RmRangesResponse> ranges = entity.getRmRanges().stream()
                    .map(this::toRangeObject)
                    .collect(Collectors.toList());
            response.setRanges(ranges);
        }
        
        response.setCreatedBy(entity.getCreatedBy());
        response.setCreatedDate(entity.getCreatedDate());
        response.setUpdatedBy(entity.getUpdatedBy());
        response.setUpdatedDate(entity.getUpdatedDate());
        response.setVerifiedBy(entity.getVerifiedBy());
        response.setVerifiedDate(entity.getVerifiedDate());
        
        return response;
    }

    public List<RateMaintenanceResponse> toObjectList(List<RateMaintenance> entities) {
        return entities.stream().map(this::toObject).toList();
    }

    private RmRanges toRangeEntity(RmRangesRequest request) {
        RmRanges range = new RmRanges();
        range.setLowerLimit(request.getLowerLimit());
        range.setUpperLimit(request.getUpperLimit());
        range.setBankShare(request.getBankShare());
        range.setAgentShare(request.getAgentShare());
        range.setFixedShare(request.getFixedShare());
        return range;
    }

    private RmRangesResponse toRangeObject(RmRanges entity) {
        RmRangesResponse response = new RmRangesResponse();
        response.setId(entity.getId());
        response.setLowerLimit(entity.getLowerLimit());
        response.setUpperLimit(entity.getUpperLimit());
        response.setBankShare(entity.getBankShare());
        response.setAgentShare(entity.getAgentShare());
        response.setFixedShare(entity.getFixedShare());
        return response;
    }
}
