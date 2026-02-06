
package co.ke.emtechhousee.emtr.Auth.Role;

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
    CREATE_SUBSIDIARY("Create Subsidiary", RoleCategories.CONFIGURATIONS.getCategory(), "subsidiary"),
    VIEW_SUBSIDIARIES("View Subsidiaries", RoleCategories.CONFIGURATIONS.getCategory(), "Subsidiary"),
    UPDATE_SUBSIDIARY("Update Subsidiary", RoleCategories.CONFIGURATIONS.getCategory(), "subsidiary"),
    DELETE_SUBSIDIARY("Delete Subsidiary", RoleCategories.CONFIGURATIONS.getCategory(), "subsidiary"),

    // -------------------------------------------------------------------------------------------------------------
    //                                              CURRENCY
    // -------------------------------------------------------------------------------------------------------------
    CREATE_CURRENCY("Create currency", RoleCategories.CONFIGURATIONS.getCategory(), "currency"),
    VIEW_CURRENCIES("View currencies", RoleCategories.CONFIGURATIONS.getCategory(), "currency"),
    UPDATE_CURRENCY("Update currency", RoleCategories.CONFIGURATIONS.getCategory(), "currency"),
    DELETE_CURRENCY("Delete currency", RoleCategories.CONFIGURATIONS.getCategory(), "currency"),
    
    // -------------------------------------------------------------------------------------------------------------
    //                                              Module Type
    // -------------------------------------------------------------------------------------------------------------
    CREATE_MODULETYPE("Create module type", RoleCategories.CONFIGURATIONS.getCategory(), "module type"),
    VIEW_MODULETYPES("View module types", RoleCategories.CONFIGURATIONS.getCategory(), "module type"),
    UPDATE_MODULETYPE("Update module type", RoleCategories.CONFIGURATIONS.getCategory(), "module type"),
    DELETE_MODULETYPE("Delete module type", RoleCategories.CONFIGURATIONS.getCategory(), "module type"),

    // -------------------------------------------------------------------------------------------------------------
    //                                              GL Maintenance
    // -------------------------------------------------------------------------------------------------------------
    CREATE_GL("Create GL", RoleCategories.CONFIGURATIONS.getCategory(), "GL maintenance"),
    VIEW_GLS("View GLs", RoleCategories.CONFIGURATIONS.getCategory(), "GL maintenance"),
    UPDATE_GL("Update GL", RoleCategories.CONFIGURATIONS.getCategory(), "GL maintenance"),
    DELETE_GL("Delete GL", RoleCategories.CONFIGURATIONS.getCategory(), "GL maintenance"),
    APPROVE_GL("Approve GL", RoleCategories.CONFIGURATIONS.getCategory(), "GL maintenance"),
    REJECT_GL("Reject GL", RoleCategories.CONFIGURATIONS.getCategory(), "GL maintenance"),

    // -------------------------------------------------------------------------------------------------------------
    //                                              File CONFIGURATIONS
    // -------------------------------------------------------------------------------------------------------------
    CREATE_FILECONFIG("Create file configuration", RoleCategories.CONFIGURATIONS.getCategory(), "file configuration"),
    VIEW_FILECONFIGS("View file configurations", RoleCategories.CONFIGURATIONS.getCategory(), "file configuration"),
    UPDATE_FILECONFIG("Update file configuration", RoleCategories.CONFIGURATIONS.getCategory(), "file configuration"),
    DELETE_FILECONFIG("Delete file configuration", RoleCategories.CONFIGURATIONS.getCategory(), "file configuration"),
    
    // -------------------------------------------------------------------------------------------------------------
    //                                              Source Location CONFIGURATIONS
    // -------------------------------------------------------------------------------------------------------------
    CREATE_SOURCELOCATION("Create source location", RoleCategories.CONFIGURATIONS.getCategory(), "source location"),
    VIEW_SOURCELOCATIONS("View source locations", RoleCategories.CONFIGURATIONS.getCategory(), "source location"),
    UPDATE_SOURCELOCATION("Update source location", RoleCategories.CONFIGURATIONS.getCategory(), "source location"),
    DELETE_SOURCELOCATION("Delete source location", RoleCategories.CONFIGURATIONS.getCategory(), "source location"),

    // -------------------------------------------------------------------------------------------------------------
    //                                              Matching CONFIGURATIONS
    // -------------------------------------------------------------------------------------------------------------
    CREATE_MATCHINGCONFIG("Create matching configuration", RoleCategories.CONFIGURATIONS.getCategory(), "matching configuration"),
    VIEW_MATCHINGCONFIGS("View matching configurations", RoleCategories.CONFIGURATIONS.getCategory(), "matching configuration"),
    UPDATE_MATCHINGCONFIG("Update matching configuration", RoleCategories.CONFIGURATIONS.getCategory(), "matching configuration"),
    DELETE_MATCHINGCONFIG("Delete matching configuration", RoleCategories.CONFIGURATIONS.getCategory(), "matching configuration");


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

