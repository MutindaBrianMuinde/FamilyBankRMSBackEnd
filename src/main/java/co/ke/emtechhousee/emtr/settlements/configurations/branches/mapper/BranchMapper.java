package co.ke.emtechhousee.emtr.settlements.configurations.branches.mapper;

import co.ke.emtechhousee.emtr.settlements.configurations.branches.Branch;
import co.ke.emtechhousee.emtr.settlements.configurations.branches.dto.BranchRequest;
import co.ke.emtechhousee.emtr.settlements.configurations.branches.dto.BranchResponse;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class BranchMapper {

    public Branch toEntity(BranchRequest request) {
        Branch entity = new Branch();
        entity.setName(request.getName());
        entity.setBranchCode(request.getBranchCode());
        entity.setLegacyCode(request.getLegacyCode());
        entity.setSettlementAccount(request.getSettlementAccount());
        entity.setCommissionAccount(request.getCommissionAccount());
        entity.setFxgainAccount(request.getFxgainAccount());
        entity.setSharedAccount(request.getSharedAccount());
        entity.setCurrency(request.getCurrency());
        entity.setSubsidiaryId(request.getSubsidiaryId());
        entity.setModuleTypeId(request.getModuleTypeId());
        entity.setType(request.getType());
        entity.setIsSpecialRate(request.getIsSpecialRate());
        entity.setSpecialRateCode(request.getSpecialRateCode());
        return entity;
    }

    public void updateEntity(Branch entity, BranchRequest request) {
        entity.setName(request.getName());
        entity.setBranchCode(request.getBranchCode());
        entity.setLegacyCode(request.getLegacyCode());
        entity.setSettlementAccount(request.getSettlementAccount());
        entity.setCommissionAccount(request.getCommissionAccount());
        entity.setFxgainAccount(request.getFxgainAccount());
        entity.setSharedAccount(request.getSharedAccount());
        entity.setCurrency(request.getCurrency());
        entity.setSubsidiaryId(request.getSubsidiaryId());
        entity.setModuleTypeId(request.getModuleTypeId());
        entity.setType(request.getType());
        entity.setIsSpecialRate(request.getIsSpecialRate());
        entity.setSpecialRateCode(request.getSpecialRateCode());
    }

    public BranchResponse toObject(Branch entity) {
        BranchResponse response = new BranchResponse();
        response.setId(entity.getId());
        response.setName(entity.getName());
        response.setBranchCode(entity.getBranchCode());
        response.setLegacyCode(entity.getLegacyCode());
        response.setSettlementAccount(entity.getSettlementAccount());
        response.setCommissionAccount(entity.getCommissionAccount());
        response.setFxgainAccount(entity.getFxgainAccount());
        response.setSharedAccount(entity.getSharedAccount());
        response.setCurrency(entity.getCurrency());
        response.setStatus(entity.getStatus());
        response.setSubsidiaryId(entity.getSubsidiaryId());
        response.setModuleTypeId(entity.getModuleTypeId());
        response.setType(entity.getType());
        response.setIsSpecialRate(entity.getIsSpecialRate());
        response.setSpecialRateCode(entity.getSpecialRateCode());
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
