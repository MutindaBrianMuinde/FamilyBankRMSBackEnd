package co.ke.emtechhousee.emtr.Auth.policies.records.requests;

import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;

public record PermissionRequestDto(
        Long id,
        String permissionName,

        String permissionDescription,

        PERMISSION_CATEGORY permissionCategory,
        String permissionSubCategory
) {
    public static Permissions fromRequestToEntity(PermissionRequestDto permisionRequestDto) {
        return Permissions.builder()
                .permissionName(permisionRequestDto.permissionName.toUpperCase())
                .permissionDescription(permisionRequestDto.permissionDescription)
                .permissionCategory(permisionRequestDto.permissionCategory)
                .permissionSubCategory(permisionRequestDto.permissionSubCategory)
                .build();
    }
}
