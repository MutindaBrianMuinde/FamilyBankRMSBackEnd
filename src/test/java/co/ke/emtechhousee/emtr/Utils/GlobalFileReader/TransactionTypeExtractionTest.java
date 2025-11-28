package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Test class for the dynamic transaction type extraction functionality
 */
@ExtendWith(MockitoExtension.class)
public class TransactionTypeExtractionTest {

    @Mock
    private co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities fileReaderUtilities;

    @InjectMocks
    private GlobalFileTypeReaders globalFileTypeReaders;

    @Test
    void testExtractUsingTrantypeIdentification_AmountColumns() {
        // Setup test data
        String[] values = {"123", "ACCOUNT001", "100.00", "0.00", "CREDIT TRANSACTION", "REF123"};
        
        ReconTypeFileInfo fileInfo = ReconTypeFileInfo.builder()
                .trantypeIdentifier("amount_columns")
                .debitAmountIdx(2)
                .creditAmountIdx(3)
                .debitIdentifier("DEBIT")
                .creditIdentifier("CREDIT")
                .build();

        // Use reflection to call private method
        String result = (String) ReflectionTestUtils.invokeMethod(globalFileTypeReaders, 
                "extractUsingTrantypeIdentification", values, fileInfo);
        
        assertEquals("DEBIT", result);
    }

    @Test
    void testExtractUsingTrantypeIdentification_Contains() {
        // Setup test data with column configs
        String[] values = {"123", "ACCOUNT001", "CREDIT TRANSACTION PAYMENT", "100.00", "REF123"};
        
        Map<String, ColumnConfig> columnConfigs = new HashMap<>();
        columnConfigs.put("tranParticular", ColumnConfig.builder()
                .name("tranParticular")
                .index(2)
                .build());
        
        ReconTypeFileInfo fileInfo = ReconTypeFileInfo.builder()
                .trantypeIdentifier("contains")
                .trantypeIdentifierValue("CREDIT")
                .trantypeColName("tranParticular")
                .columnConfigs(columnConfigs)
                .debitIdentifier("D")
                .creditIdentifier("C")
                .build();

        // Use reflection to call private method
        String result = (String) ReflectionTestUtils.invokeMethod(globalFileTypeReaders, 
                "extractUsingTrantypeIdentification", values, fileInfo);
        
        assertEquals("D", result); // Should return debit identifier when pattern matches
    }

    @Test
    void testExtractUsingTrantypeIdentification_StartsWith() {
        // Setup test data
        String[] values = {"123", "ACCOUNT001", "PAY-SALARY-001", "100.00", "REF123"};
        
        Map<String, ColumnConfig> columnConfigs = new HashMap<>();
        columnConfigs.put("tranParticular", ColumnConfig.builder()
                .name("tranParticular")
                .index(2)
                .build());
        
        ReconTypeFileInfo fileInfo = ReconTypeFileInfo.builder()
                .trantypeIdentifier("starts_with")
                .trantypeIdentifierValue("PAY")
                .trantypeColName("tranParticular")
                .columnConfigs(columnConfigs)
                .debitIdentifier("DEBIT")
                .creditIdentifier("CREDIT")
                .build();

        // Use reflection to call private method
        String result = (String) ReflectionTestUtils.invokeMethod(globalFileTypeReaders, 
                "extractUsingTrantypeIdentification", values, fileInfo);
        
        assertEquals("DEBIT", result);
    }

    @Test
    void testExtractUsingTrantypeIdentification_Regex() {
        // Setup test data
        String[] values = {"123", "ACCOUNT001", "TRANSFER TO ACC-12345", "100.00", "REF123"};
        
        Map<String, ColumnConfig> columnConfigs = new HashMap<>();
        columnConfigs.put("tranParticular", ColumnConfig.builder()
                .name("tranParticular")
                .index(2)
                .build());
        
        ReconTypeFileInfo fileInfo = ReconTypeFileInfo.builder()
                .trantypeIdentifier("regex")
                .trantypeIdentifierValue("TRANSFER.*ACC-\\d+")
                .trantypeColName("tranParticular")
                .columnConfigs(columnConfigs)
                .debitIdentifier("TRANSFER_OUT")
                .creditIdentifier("TRANSFER_IN")
                .build();

        // Use reflection to call private method
        String result = (String) ReflectionTestUtils.invokeMethod(globalFileTypeReaders, 
                "extractUsingTrantypeIdentification", values, fileInfo);
        
        assertEquals("TRANSFER_OUT", result);
    }

    @Test
    void testExtractUsingTrantypeIdentification_Column() {
        // Setup test data
        String[] values = {"123", "ACCOUNT001", "DEBIT", "100.00", "PURCHASE TRANSACTION", "REF123"};
        
        Map<String, ColumnConfig> columnConfigs = new HashMap<>();
        columnConfigs.put("tranType", ColumnConfig.builder()
                .name("tranType")
                .index(2)
                .build());
        
        ReconTypeFileInfo fileInfo = ReconTypeFileInfo.builder()
                .trantypeIdentifier("column")
                .trantypeColName("tranType")
                .columnConfigs(columnConfigs)
                .build();

        // Use reflection to call private method
        String result = (String) ReflectionTestUtils.invokeMethod(globalFileTypeReaders, 
                "extractUsingTrantypeIdentification", values, fileInfo);
        
        assertEquals("DEBIT", result);
    }

    @Test
    void testExtractUsingTrantypeIdentification_FallbackToLegacy() {
        // Setup test data with no identifier - should fallback to legacy
        String[] values = {"123", "ACCOUNT001", "CREDIT", "100.00", "REF123"};
        
        ReconTypeFileInfo fileInfo = ReconTypeFileInfo.builder()
                .trantypeIdentifier(null) // No identifier set
                .tranTypeIdx(2) // Legacy field
                .build();

        // Use reflection to call private method
        String result = (String) ReflectionTestUtils.invokeMethod(globalFileTypeReaders, 
                "extractUsingTrantypeIdentification", values, fileInfo);
        
        assertEquals("CREDIT", result);
    }

    @Test
    void testExtractUsingTrantypeIdentification_InvalidIdentifier() {
        // Setup test data with invalid identifier
        String[] values = {"123", "ACCOUNT001", "CREDIT", "100.00", "REF123"};
        
        ReconTypeFileInfo fileInfo = ReconTypeFileInfo.builder()
                .trantypeIdentifier("invalid_method")
                .tranTypeIdx(2) // Should fallback to this
                .build();

        // Use reflection to call private method
        String result = (String) ReflectionTestUtils.invokeMethod(globalFileTypeReaders, 
                "extractUsingTrantypeIdentification", values, fileInfo);
        
        assertEquals("CREDIT", result); // Should fallback to legacy extraction
    }
}