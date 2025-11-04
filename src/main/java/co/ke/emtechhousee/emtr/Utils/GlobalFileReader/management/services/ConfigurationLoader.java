package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ProductsConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.ProductConfigNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRColumnConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRFileColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRFiletypeConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRProductConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRReconTypeConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.GFRFileColumnConfigRepo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.GFRFiletypeConfigRepo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.GFRProductConfigRepo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.GFRReconTypeConfigRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConfigurationLoader {
    private final GFRProductConfigRepo productRepository;
    private final GFRReconTypeConfigRepo reconTypeRepository;
    private final GFRFiletypeConfigRepo fileTypeRepository;
    private final GFRFileColumnConfigRepo columnRepository;

    public ProductsConfig loadFromDatabase(String configName, String reconType, String fileType, String mgtType) {
        try {
            log.info("Loading product config from database {}", (reconType + "_"+ fileType + "_" +mgtType+"_CONFIG").toUpperCase());
            Optional<GFRProductConfig> product = productRepository.findByConfigName(configName);
            if (product.isEmpty()) {
                log.info("File not found for provessing");
                throw new ProductConfigNotFoundException("Product GFR configurations not found");
            }

            log.info("product config id {}, mgtType {}", product.get().getId(), configName);
            GFRReconTypeConfig gfrReconType = reconTypeRepository.findByProductAndConfigName(product.get().getId(), configName)
                    .orElseThrow(() -> new ProductConfigNotFoundException("Recon type GFR configuration not found"));

            GFRFiletypeConfig gfileType = fileTypeRepository.findByReconTypeAndFileType(gfrReconType.getId(), fileType)
                    .orElseThrow(() -> new ProductConfigNotFoundException("File type GFR configuration not found"));

            return mapToProductsConfig(product.get(), gfrReconType, gfileType);
        }catch (Exception e){
            throw new ProductConfigNotFoundException("Product GFR configurations not found");
        }
    }

    private ProductsConfig mapToProductsConfig(GFRProductConfig product,
                                               GFRReconTypeConfig reconType,
                                               GFRFiletypeConfig fileType) {
        ProductsConfig config = new ProductsConfig();
        Map<String, Map<String, ProductsConfig.RecontypeConfig>> productsMap = new HashMap<>();

        // Create RecontypeConfig
        ProductsConfig.RecontypeConfig recontypeConfig = new ProductsConfig.RecontypeConfig();

        // Create FileTypeConfig
        ProductsConfig.FileTypeConfig fileTypeConfig = new ProductsConfig.FileTypeConfig();
        fileTypeConfig.setType(fileType.getFileType());
        fileTypeConfig.setSkipLines(fileType.getSkipLines());
        fileTypeConfig.setSheetIndex(fileType.getSheetIndex());
        fileTypeConfig.setTotalColumns(fileType.getTotalColumns());
        fileTypeConfig.setDelimiter(fileType.getDelimiter());
        fileTypeConfig.setAmountFormat(fileType.getAmountFormat());

        // Map columns
        Map<String, ProductsConfig.Column> columnsMap = new HashMap<>();
        for (GFRFileColumnConfig columnEntity : fileType.getColumns()) {
            ProductsConfig.Column column = new ProductsConfig.Column();
            column.setIndex(columnEntity.getColIndex());
            column.setHeader(columnEntity.getHeader());
            column.setFormat(columnEntity.getFormat());
            column.setMandatory(columnEntity.getMandatory() != null ? columnEntity.getMandatory() : true);
            columnsMap.put(columnEntity.getColName(), column);
        }
        fileTypeConfig.setColumns(columnsMap);

        // Set file types
        recontypeConfig.setFileTypes(List.of(fileTypeConfig));

        // Build the nested map structure
        Map<String, ProductsConfig.RecontypeConfig> recontypeMap = new HashMap<>();
        recontypeMap.put(reconType.getReconType(), recontypeConfig);
        productsMap.put(product.getConfigName(), recontypeMap);

        config.setProducts(productsMap);
        return config;
    }

    public ProductsConfig mapPreviewToProductsConfig(GFRProductConfigRequest request) {
        ProductsConfig config = new ProductsConfig();

        // FileTypeConfig
        ProductsConfig.FileTypeConfig fileTypeConfig = new ProductsConfig.FileTypeConfig();
        fileTypeConfig.setType(request.getFileType());
        fileTypeConfig.setSkipLines(request.getSkipLines());
        fileTypeConfig.setDelimiter(request.getDelimiter());
        fileTypeConfig.setAmountFormat(request.getAmountFormat());
        fileTypeConfig.setTotalColumns(request.getTotalColumns());

        // Convert List → Map
        Map<String, ProductsConfig.Column> columnMap = new HashMap<>();
        for (GFRColumnConfigRequest col : request.getColumns()) {
            ProductsConfig.Column column = new ProductsConfig.Column();
            column.setColName(col.getColName());
            column.setIndex(col.getColIndex());
            column.setFormat(col.getFormat());
            column.setMandatory(col.getMandatory());
            columnMap.put(col.getColName(), column);
        }
        fileTypeConfig.setColumns(columnMap);

        ProductsConfig.RecontypeConfig recontypeConfig = new ProductsConfig.RecontypeConfig();
        recontypeConfig.setFileTypes(List.of(fileTypeConfig));

        Map<String, Map<String, ProductsConfig.RecontypeConfig>> productsMap = new HashMap<>();
        productsMap
                .computeIfAbsent(request.getConfigName(), k -> new HashMap<>())
                .put(request.getReconType(), recontypeConfig);

        config.setProducts(productsMap);

        return config;
    }


}
