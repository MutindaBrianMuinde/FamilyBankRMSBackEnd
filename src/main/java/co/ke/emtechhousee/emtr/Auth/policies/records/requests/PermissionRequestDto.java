package co.ke.emtechhousee.emtr.Auth.policies.records.requests;

import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PermissionCategory;

public record PermissionRequestDto(
        Long id,
        String permissionName,

        String permissionDescription,

        PermissionCategory permissionCategory
) {
    public static Permissions fromRequestToEntity(PermissionRequestDto permisionRequestDto) {
        return Permissions.builder()
                .permissionName(permisionRequestDto.permissionName)
                .permissionDescription(permisionRequestDto.permissionDescription)
                .permissionCategory(permisionRequestDto.permissionCategory)
                .build();
    }
}
