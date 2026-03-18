package co.ke.emtechhousee.emtr.Auth.policies.records.responses;

import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;

public record PermissionsResponseDTO(
        Long id,
        String permissionName,

        String permissionDescription,

        PERMISSION_CATEGORY permissionCategory

//        String createdBy

) {
    public static PermissionsResponseDTO toPermissionsResponseDTO(Permissions permissions) {
        return new PermissionsResponseDTO(
                permissions.getId(),
                permissions.getPermissionName(),
                permissions.getPermissionDescription(),
                permissions.getPermissionCategory());
//                permissions.getCreatedBy());

    }
}
