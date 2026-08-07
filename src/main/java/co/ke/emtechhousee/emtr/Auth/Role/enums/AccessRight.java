
package co.ke.emtechhousee.emtr.Auth.Role.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;

/**
 * AccessRights enum contains all the atomic privileges in the system.
 * They should follow the convection:
 *
 * @ACCESSRIGHT("user friendly name", "category", "subcategory")
 * @Category: This represents the generalization under which the access right fall e.g. access control, cards,
 * nostros, etc
 * - category too should be named in a way that the user can understand as it will be used
 * to map the roles in the frontend.
 * @Subcategory: This represents the module under which the privilege fall, e.g. ATM, USERS,etc.
 * - the subcategory should be understandable to the normal user too as it will be presented to the user.
 * @NB: In a nutshell, anything inside the constructor i.e. brackets, will be visible to the user. kindly make sure
 * it can be understood by anyone within the bank sector.
 */

@Getter
@RequiredArgsConstructor
public enum AccessRight {
    // -------------------------------------------------------------------------------------------------------------
    //                                              ROLES
    // -------------------------------------------------------------------------------------------------------------
    CREATE_ROLE("Create Role", RoleCategories.ACCESS_CONTROL.getCategory(), "roles"),
    VIEW_ROLES("View Roles", RoleCategories.ACCESS_CONTROL.getCategory(), "roles"),
    UPDATE_ROLE("Update Role", RoleCategories.ACCESS_CONTROL.getCategory(), "roles"),
    DELETE_ROLE("Delete Role", RoleCategories.ACCESS_CONTROL.getCategory(), "roles"),

    // -------------------------------------------------------------------------------------------------------------
    //                                              USERS
    // -------------------------------------------------------------------------------------------------------------
    CREATE_USER("Create User", RoleCategories.ACCESS_CONTROL.getCategory(), "users"),
    VIEW_USERS("View Users", RoleCategories.ACCESS_CONTROL.getCategory(), "users"),
    UPDATE_USER("Update User", RoleCategories.ACCESS_CONTROL.getCategory(), "users"),
    DELETE_USER("Delete User", RoleCategories.ACCESS_CONTROL.getCategory(), "users"),

    // -------------------------------------------------------------------------------------------------------------
    //                                              AUDIT
    // -------------------------------------------------------------------------------------------------------------
    VIEW_AUDITTRAIL("View audit trail", RoleCategories.AUDIT.getCategory(), "audit trail"),

    // -------------------------------------------------------------------------------------------------------------
    //                                              SUBSIDIARIES
    // -------------------------------------------------------------------------------------------------------------
    CREATE_SUBSIDIARY("Create Subsidiary", RoleCategories.ACCESS_CONTROL.getCategory(), "users");


    private final String name;
    private final String category;
    private final String subCategory;

    /**
     * fromString - this function maps an access right string to its respective value in the enum. this
     * method ensures that if an access right is deleted the system won't raise any error on startup.
     *
     * @param value: the string representation of the enum value e.g. VERIFY_UGANDA_MTN_C2B_RECON
     * @return null | AccessRight: an access right based on the provided value or null if the value do not exist.
     */
    public static @Nullable AccessRight fromString(String value) {
        try {
            return AccessRight.valueOf(value);
        } catch (Exception ignored) {
            return null;
        }
    }
}

