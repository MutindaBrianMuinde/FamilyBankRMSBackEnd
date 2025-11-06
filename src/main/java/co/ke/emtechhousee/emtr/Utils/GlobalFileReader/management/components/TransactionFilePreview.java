package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components;

 import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.GlobalFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionFilePreview {

    private final GlobalFileReader globalFileReader;
    private final ReconFileRepository reconFileRepository;
    private final GlobalFileReaderUtilities fileReaderUtilities;


    public Pair<ReconTypeFileInfo, List<TransactionRecord>> checkReconciliationFile(String reconDate, GFRProductConfigRequest previewRequest) throws IOException {
        // Fetch recon config
        ReconFileConfig reconFileConfig = reconFileRepository
                .findByReconTypeAndFileType(previewRequest.getReconType(), previewRequest.getFileType())
                .orElseThrow(() -> new RuntimeException(previewRequest.getFileType() + " file for selected date not available for processing"));

        Pair<ReconTypeFileInfo, List<TransactionRecord>> transactions = null;

        File fileDir = new File(reconFileConfig.getLocalFilePath());
        if (fileDir.isDirectory() && fileDir.exists()) {
            File[] files;
            switch (reconFileConfig.getFileExtension()) {
                case ".txt" -> {
                    files = fileDir.listFiles(file -> file.getName()
                            .equals(reconFileConfig.getFileName() + reconDate.replace("-", "")
                                    .toLowerCase() + reconFileConfig.getFileExtension()));

                }
                case ".CSV" -> {
                    log.info("File directory {}", fileDir.getAbsolutePath());
                    files = fileDir.listFiles(file -> file.getName().contains(reconFileConfig.getFileName() + reconDate.replace("-", "")));
                }
                default -> {
                    throw new RuntimeException("Unknown file extension");
                }
            }
            List<File> reconFiles = Arrays.asList(files);
            transactions = globalFileReader.readTransactionsFile(previewRequest.getReconType(), previewRequest.getFileType(), previewRequest.getMgtType(), reconFiles, "Preview", previewRequest);
        }

        return transactions;

    }

}
