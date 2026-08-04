package co.ke.emtechhousee.emtr.Settlements.configurations.branches.mapper;

import co.ke.emtechhousee.emtr.Settlements.configurations.branches.Branch;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto.BranchRequest;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto.BranchResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class BranchMapper {

    public Branch toEntity(BranchRequest request, Subsidiary subsidiary, ModuleType moduleType) {
        Branch entity = new Branch();
        entity.setName(request.getName());
        entity.setBranchCode(request.getBranchCode());
        entity.setLegacyCode(request.getLegacyCode());
        entity.setTerminalId(request.getTerminalId());
        entity.setSettlementAccount(request.getSettlementAccount());
        entity.setCommissionAccount(request.getCommissionAccount());
        entity.setFxgainAccount(request.getFxgainAccount());
        entity.setSharedAccount(request.getSharedAccount());
        entity.setCurrency(request.getCurrency());
        entity.setSubsidiary(subsidiary);
        entity.setModuleType(moduleType);
        entity.setType(request.getType());
        entity.setIsSpecialRate(request.getIsSpecialRate());
        entity.setSpecialRateCode(request.getSpecialRateCode());
        entity.setIsHeadOffice(Boolean.TRUE.equals(request.getIsHeadOffice()));
        return entity;
    }

    public void updateEntity(Branch entity, BranchRequest request, Subsidiary subsidiary, ModuleType moduleType) {
        entity.setName(request.getName());
        entity.setBranchCode(request.getBranchCode());
        entity.setLegacyCode(request.getLegacyCode());
        entity.setTerminalId(request.getTerminalId());
        entity.setSettlementAccount(request.getSettlementAccount());
        entity.setCommissionAccount(request.getCommissionAccount());
        entity.setFxgainAccount(request.getFxgainAccount());
        entity.setSharedAccount(request.getSharedAccount());
        entity.setCurrency(request.getCurrency());
        entity.setSubsidiary(subsidiary);
        entity.setModuleType(moduleType);
        entity.setType(request.getType());
        entity.setIsSpecialRate(request.getIsSpecialRate());
        entity.setSpecialRateCode(request.getSpecialRateCode());
        entity.setIsHeadOffice(Boolean.TRUE.equals(request.getIsHeadOffice()));
    }

    public BranchResponse toObject(Branch entity) {
        BranchResponse response = new BranchResponse();
        response.setId(entity.getId());
        response.setName(entity.getName());
        response.setBranchCode(entity.getBranchCode());
        response.setLegacyCode(entity.getLegacyCode());
        response.setTerminalId(entity.getTerminalId());
        response.setSettlementAccount(entity.getSettlementAccount());
        response.setCommissionAccount(entity.getCommissionAccount());
        response.setFxgainAccount(entity.getFxgainAccount());
        response.setSharedAccount(entity.getSharedAccount());
        response.setCurrency(entity.getCurrency());
        response.setStatus(entity.getStatus());
        response.setSubsidiaryId(entity.getSubsidiary().getId());
        response.setSubsidiaryName(entity.getSubsidiary().getSubsidiaryName());
        response.setModuleTypeId(entity.getModuleType().getId());
        response.setModuleTypeName(entity.getModuleType().getModuleName());
        response.setType(entity.getType());
        response.setIsSpecialRate(entity.getIsSpecialRate());
        response.setSpecialRateCode(entity.getSpecialRateCode());
        response.setIsHeadOffice(entity.getIsHeadOffice());
        response.setCreatedBy(entity.getCreatedBy());
        response.setCreatedDate(entity.getCreatedDate());
        response.setUpdatedBy(entity.getUpdatedBy());
        response.setUpdatedDate(entity.getUpdatedDate());
        response.setVerifiedBy(entity.getVerifiedBy());
        response.setVerifiedDate(entity.getVerifiedDate());
        return response;
    }

    public List<BranchResponse> toObjectList(List<Branch> entities) {
        return entities.stream().map(this::toObject).toList();
    }
}
