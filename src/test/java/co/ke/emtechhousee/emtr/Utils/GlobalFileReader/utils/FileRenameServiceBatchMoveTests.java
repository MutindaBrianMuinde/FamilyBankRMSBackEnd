package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.FileDestinationDTO;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Unit tests for the per-file-config batch-move matching logic in
 * {@link FileRenameService}: date+extension stripping, exact match (with a
 * single trailing underscore normalized), destination grouping, and routing of
 * unmatched files to the unknown bucket.
 *
 * <p>These cover the exact surface of the production bug where every renamed
 * file was moved to the first config's local path. The assertions prove each
 * renamed file now resolves to its own config's destination.
 */
class FileRenameServiceBatchMoveTests {

    private final FileRenameService service = new FileRenameService();

    // --- stripDateAndExtension -------------------------------------------------

    @Test
    void stripDateAndExtension_removesTrailingDateAndXls() {
        assertEquals("Inward_Session54", service.stripDateAndExtension("Inward_Session54_20260929.xls"));
        assertEquals("Outward_Session54", service.stripDateAndExtension("Outward_Session54_20260929.xlsx"));
    }

    @Test
    void stripDateAndExtension_caseInsensitiveExtension() {
        assertEquals("Inward_Session54", service.stripDateAndExtension("Inward_Session54_20260929.XLS"));
    }

    @Test
    void stripDateAndExtension_fallsBackToExtensionOnlyWhenNoDate() {
        // File that failed to rename / has no date segment: only extension stripped.
        assertEquals("Report123", service.stripDateAndExtension("Report123.xls"));
    }

    // --- normalizeKey ----------------------------------------------------------

    @Test
    void normalizeKey_trimsSingleTrailingUnderscore() {
        assertEquals("Inward_Session54", service.normalizeKey("Inward_Session54_"));
        assertEquals("Inward_Session54", service.normalizeKey("Inward_Session54"));
        assertEquals("Inward_Session54", service.normalizeKey("  Inward_Session54_  "));
    }

    // --- buildDestinationIndex + resolveDestination (the routing decision) -----

    @Test
    void resolveDestination_routesEachFileToItsOwnLocalPath() {
        List<FileDestinationDTO> destinations = Arrays.asList(
                new FileDestinationDTO("Inward_Session54", "/data/FCY/FCY_Inward"),
                new FileDestinationDTO("Outward_Session54", "/data/FCY/FCY_Outward"),
                // stored with a trailing underscore — must still match
                new FileDestinationDTO("Charges_Session54_", "/data/FCY/FCY_Charges"));

        Map<String, String> index = service.buildDestinationIndex(destinations);

        assertEquals("/data/FCY/FCY_Inward",
                service.resolveDestination("Inward_Session54_20260929.xls", index));
        assertEquals("/data/FCY/FCY_Outward",
                service.resolveDestination("Outward_Session54_20260929.xlsx", index));
        // Renamed file has no trailing underscore but config does -> normalized match.
        assertEquals("/data/FCY/FCY_Charges",
                service.resolveDestination("Charges_Session54_20260929.xls", index));
    }

    @Test
    void resolveDestination_regressionNotAllFilesToFirstDestination() {
        // Reproduces the prod symptom: with two configs, the two files must land
        // in DIFFERENT folders, not both in the first.
        List<FileDestinationDTO> destinations = Arrays.asList(
                new FileDestinationDTO("Inward_Session54", "/data/FCY/FCY_Thirdparty"),
                new FileDestinationDTO("Outward_Session54", "/data/FCY/FCY_Outward"));
        Map<String, String> index = service.buildDestinationIndex(destinations);

        String inwardDest = service.resolveDestination("Inward_Session54_20260929.xls", index);
        String outwardDest = service.resolveDestination("Outward_Session54_20260929.xls", index);

        assertEquals("/data/FCY/FCY_Thirdparty", inwardDest);
        assertEquals("/data/FCY/FCY_Outward", outwardDest);
        // The whole point of the fix: they are not the same folder.
        org.junit.jupiter.api.Assertions.assertNotEquals(inwardDest, outwardDest);
    }

    @Test
    void resolveDestination_unmatchedReturnsNullForUnknownRouting() {
        List<FileDestinationDTO> destinations = Arrays.asList(
                new FileDestinationDTO("Inward_Session54", "/data/FCY/FCY_Inward"));
        Map<String, String> index = service.buildDestinationIndex(destinations);

        // No config named "Unknown_Session99" -> null -> caller sends to unknown/.
        assertNull(service.resolveDestination("Unknown_Session99_20260929.xls", index));
    }

    @Test
    void buildDestinationIndex_skipsNullEntries() {
        List<FileDestinationDTO> destinations = Arrays.asList(
                new FileDestinationDTO("Inward_Session54", "/data/FCY/FCY_Inward"),
                new FileDestinationDTO(null, "/data/ignored"),
                new FileDestinationDTO("NoPath_Session1", null));
        Map<String, String> index = service.buildDestinationIndex(destinations);

        assertEquals(1, index.size());
        assertEquals("/data/FCY/FCY_Inward", index.get("Inward_Session54"));
    }
}
