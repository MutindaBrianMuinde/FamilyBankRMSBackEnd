package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ProductsConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.ProductConfigNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRColumnConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.*;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.*;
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
    private final GFRTrantypeFilterRepo trantypeFilterRepository;
    private final GFRLineFilterRepo lineFilterRepository;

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

            GFRTrantypeFilter trantypeFilter = trantypeFilterRepository.findByFileType(gfileType.getId())
                    .orElseThrow(() -> new ProductConfigNotFoundException("Transaction type filters for GFR configuration not found"));

            GFRLineFilter lineFilter = lineFilterRepository.findByFileType(gfileType.getId())
                    .orElseThrow(() -> new ProductConfigNotFoundException("Transaction type filters for GFR configuration not found"));

            return mapToProductsConfig(product.get(), gfrReconType, gfileType, lineFilter, trantypeFilter);
        }catch (Exception e){
            throw new ProductConfigNotFoundException("Product GFR configurations not found");
        }
    }

    private ProductsConfig mapToProductsConfig(GFRProductConfig product,
                                               GFRReconTypeConfig reconType,
                                               GFRFiletypeConfig fileType,
                                               GFRLineFilter lineFilter,
                                               GFRTrantypeFilter trantypeFilter
                                               ) {
        ProductsConfig config = new ProductsConfig();
        Map<String, Map<String, ProductsConfig.RecontypeConfig>> productsMap = new HashMap<>();

        // Create RecontypeConfig
        ProductsConfig.RecontypeConfig recontypeConfig = new ProductsConfig.RecontypeConfig();

        // Create FileTypeConfig
        ProductsConfig.FileTypeConfig fileTypeConfig = new ProductsConfig.FileTypeConfig();
        fileTypeConfig.setType(fileType.getFileType());
         fileTypeConfig.setSheetIndex(fileType.getSheetIndex());
        fileTypeConfig.setTotalColumns(fileType.getTotalColumns());
        fileTypeConfig.setDelimiter(fileType.getDelimiter());
        fileTypeConfig.setAmountFormat(fileType.getAmountFormat());

        // setup Linefilters
        ProductsConfig.LineFilter lineFilterConfig = new ProductsConfig.LineFilter();
        lineFilter.setLineIdentifierType(lineFilter.getLineIdentifierType());
        lineFilter.setLineIdentifierValue(lineFilter.getLineIdentifierValue());
        lineFilter.setSkipHeaderLines(lineFilter.getSkipHeaderLines());
        lineFilter.setSkipFooterLines(lineFilter.getSkipFooterLines());

        // setup trantype filters
        ProductsConfig.TrantypeFilter trantypeFilterConfig = new ProductsConfig.TrantypeFilter();
        trantypeFilter.setTranTypeIdentifier(trantypeFilter.getTranTypeIdentifier());
        trantypeFilter.setTranTypeIdentifierValue(trantypeFilter.getTranTypeIdentifierValue());
        trantypeFilter.setColName(trantypeFilter.getColName());
        trantypeFilter.setDebitIdentifier(trantypeFilter.getDebitIdentifier());
        trantypeFilter.setCreditIdentifier(trantypeFilter.getCreditIdentifier());

        fileTypeConfig.setLineFilter(lineFilterConfig);
        fileTypeConfig.setTrantypeFilter(trantypeFilterConfig);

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
        fileTypeConfig.setDelimiter(request.getDelimiter());
        fileTypeConfig.setAmountFormat(request.getAmountFormat());
        fileTypeConfig.setTotalColumns(request.getTotalColumns());

        // setup Linefilters
        ProductsConfig.LineFilter lineFilter = new ProductsConfig.LineFilter();
        lineFilter.setIdentifier(request.getLineFilter().getLineIdentifierType());
        lineFilter.setValue(request.getLineFilter().getLineIdentifierValue());
        lineFilter.setSkipHeaderLines(request.getLineFilter().getSkipHeaderLines());
        lineFilter.setSkipFooterLines(request.getLineFilter().getSkipFooterLines());

        // setup trantype filters
        ProductsConfig.TrantypeFilter trantypeFilter = new ProductsConfig.TrantypeFilter();
        trantypeFilter.setIdentifier(request.getTrantypeFilter().getTranTypeIdentifier());
        trantypeFilter.setIdentifierValue(request.getTrantypeFilter().getTranTypeIdentifierValue());
        trantypeFilter.setColName(request.getTrantypeFilter().getColName());
        trantypeFilter.setDebitIdentifier(request.getTrantypeFilter().getDebitIdentifier());
        trantypeFilter.setCreditIdentifier(request.getTrantypeFilter().getCreditIdentifier());

        fileTypeConfig.setLineFilter(lineFilter);
        fileTypeConfig.setTrantypeFilter(trantypeFilter);

        // Convert List → Map
        Map<String, ProductsConfig.Column> columnMap = new HashMap<>();
        for (GFRColumnConfigRequest col : request.getColumns()) {
            ProductsConfig.Column column = new ProductsConfig.Column();
            column.setColName(col.getColName());
            column.setIndex(col.getColIndex());
            column.setFormat(col.getFormat());
            column.setHeader(col.getHeader());
            column.setType(col.getType());
            column.setMandatory(col.getMandatory());
            column.setStartPosition(col.getStartPosition());
            column.setEndPosition(col.getEndPosition());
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