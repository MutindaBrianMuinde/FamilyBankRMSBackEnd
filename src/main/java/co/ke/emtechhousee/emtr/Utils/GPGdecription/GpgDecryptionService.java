package co.ke.emtechhousee.emtr.Utils.GPGdecription;

import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openpgp.*;
import org.bouncycastle.openpgp.operator.jcajce.JcaKeyFingerprintCalculator;
import org.bouncycastle.openpgp.operator.jcajce.JcePBESecretKeyDecryptorBuilder;
import org.bouncycastle.openpgp.operator.jcajce.JcePublicKeyDataDecryptorFactoryBuilder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.Security;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Slf4j
@Service
public class GpgDecryptionService {

    private static final String SECRET_KEY_PATH =
            "E:\\FamilyBankFiles\\Re VISA Settlement Files\\pgp keys\\pgp keys\\family bank key (used for decrypting files from paynet).gpg";
    private static final String PASSPHRASE = "visa2014";

    static {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    /**
     * Decrypts a PGP-encrypted file from disk (identified by its absolute path) using the
     * given secret-key file and passphrase, then saves the result into {@code targetDirectory}.
     * If the decrypted content is a ZIP it is automatically extracted there.
     *
     * @param encryptedFile   the encrypted file on disk
     * @param keyFilePath     absolute path to the PGP secret-key ring (.gpg / .asc)
     * @param passphrase      passphrase for the secret key
     * @param targetDirectory folder where decrypted / extracted files are written
     * @return list of absolute paths of every file saved
     * @throws Exception if decryption or extraction fails
     */
    public List<String> decryptFile(File encryptedFile, String keyFilePath,
                                    String passphrase, String targetDirectory) throws Exception {
        log.info("Starting GPG decryption for file: {} using key: {}", encryptedFile.getName(), keyFilePath);

        byte[] decryptedBytes;

        try (InputStream encryptedStream = PGPUtil.getDecoderStream(new BufferedInputStream(new FileInputStream(encryptedFile)));
             InputStream keyStream = new BufferedInputStream(new FileInputStream(keyFilePath))) {

            PGPSecretKeyRingCollection secretKeyRings = new PGPSecretKeyRingCollection(
                    PGPUtil.getDecoderStream(keyStream),
                    new JcaKeyFingerprintCalculator()
            );

            PGPObjectFactory pgpFactory = new PGPObjectFactory(encryptedStream, new JcaKeyFingerprintCalculator());
            Object obj = pgpFactory.nextObject();
            if (!(obj instanceof PGPEncryptedDataList)) {
                obj = pgpFactory.nextObject();
            }
            if (!(obj instanceof PGPEncryptedDataList encryptedDataList)) {
                throw new PGPException("Not a valid PGP encrypted message");
            }

            PGPPublicKeyEncryptedData pbe = null;
            PGPPrivateKey privateKey = null;
            Iterator<PGPEncryptedData> it = encryptedDataList.getEncryptedDataObjects();
            while (privateKey == null && it.hasNext()) {
                pbe = (PGPPublicKeyEncryptedData) it.next();
                privateKey = findPrivateKey(secretKeyRings, pbe.getKeyID(), passphrase.toCharArray());
            }
            if (privateKey == null || pbe == null) {
                throw new PGPException("Secret key not found or passphrase is incorrect.");
            }

            try (InputStream clear = pbe.getDataStream(
                    new JcePublicKeyDataDecryptorFactoryBuilder()
                            .setProvider(BouncyCastleProvider.PROVIDER_NAME)
                            .build(privateKey))) {

                PGPObjectFactory plainFactory = new PGPObjectFactory(clear, new JcaKeyFingerprintCalculator());
                Object message = plainFactory.nextObject();
                if (message instanceof PGPCompressedData compressedData) {
                    plainFactory = new PGPObjectFactory(compressedData.getDataStream(), new JcaKeyFingerprintCalculator());
                    message = plainFactory.nextObject();
                }

                // Skip one-pass signature header (signed+encrypted messages)
                if (message instanceof PGPOnePassSignatureList) {
                    message = plainFactory.nextObject();
                }

                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                if (message instanceof PGPLiteralData literalData) {
                    try (InputStream ls = literalData.getInputStream()) {
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = ls.read(buf)) != -1) bos.write(buf, 0, n);
                    }
                } else {
                    throw new PGPException("Unexpected message type: " + message.getClass().getName());
                }

                if (pbe.isIntegrityProtected() && !pbe.verify()) {
                    throw new PGPException("Message integrity check failed.");
                }
                decryptedBytes = bos.toByteArray();
            }
        }

        Path targetDir = (targetDirectory != null && !targetDirectory.isBlank())
                ? Paths.get(targetDirectory)
                : Paths.get(System.getProperty("java.io.tmpdir"));
        Files.createDirectories(targetDir);

        List<String> savedPaths = new ArrayList<>();

        if (isZip(decryptedBytes)) {
            log.info("Decrypted content is a ZIP archive – extracting into: {}", targetDir);
            try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(decryptedBytes))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    Path outPath = targetDir.resolve(entry.getName()).normalize();
                    if (!outPath.startsWith(targetDir)) {
                        log.warn("Skipping unsafe ZIP entry: {}", entry.getName());
                        zis.closeEntry();
                        continue;
                    }
                    if (entry.isDirectory()) {
                        Files.createDirectories(outPath);
                        zis.closeEntry();
                        continue;
                    }
                    Files.createDirectories(outPath.getParent());
                    try (OutputStream fos = Files.newOutputStream(outPath)) {
                        byte[] buf = new byte[4096];
                        int len;
                        while ((len = zis.read(buf)) != -1) fos.write(buf, 0, len);
                    }
                    zis.closeEntry();
                    savedPaths.add(outPath.toAbsolutePath().toString());
                    log.info("Extracted: {}", outPath.toAbsolutePath());
                }
            }
        } else {
            String outputFilename = encryptedFile.getName()
                    .replaceAll("(?i)\\.pgp$", "")
                    .replaceAll("(?i)\\.gpg$", "");
            Path outputPath = targetDir.resolve(outputFilename);
            Files.write(outputPath, decryptedBytes);
            savedPaths.add(outputPath.toAbsolutePath().toString());
            log.info("GPG decryption successful. Decrypted file saved to: {}", outputPath.toAbsolutePath());
        }

        return savedPaths;
    }

    /**
     * Decrypts a PGP-encrypted file uploaded as a MultipartFile and saves the
     * decrypted output to the given source directory.
     * If the decrypted content is a ZIP archive it is automatically extracted;
     * all extracted files land in the same sourceDirectory.
     *
     * @param encryptedFile   the uploaded encrypted file
     * @param sourceDirectory the directory where the decrypted file(s) will be saved
     * @return list of absolute paths of every file that was saved
     * @throws Exception if decryption or extraction fails
     */
    public List<String> decrypt(MultipartFile encryptedFile, String sourceDirectory) throws Exception {
        log.info("Starting GPG decryption for file: {}", encryptedFile.getOriginalFilename());

        byte[] decryptedBytes;

        try (InputStream encryptedStream = PGPUtil.getDecoderStream(encryptedFile.getInputStream());
             InputStream keyStream = new BufferedInputStream(new FileInputStream(SECRET_KEY_PATH))) {

            PGPSecretKeyRingCollection secretKeyRings = new PGPSecretKeyRingCollection(
                    PGPUtil.getDecoderStream(keyStream),
                    new JcaKeyFingerprintCalculator()
            );

            PGPObjectFactory pgpFactory = new PGPObjectFactory(encryptedStream, new JcaKeyFingerprintCalculator());
            Object obj = pgpFactory.nextObject();

            // Handle optional PGP marker packet
            if (!(obj instanceof PGPEncryptedDataList)) {
                obj = pgpFactory.nextObject();
            }

            if (!(obj instanceof PGPEncryptedDataList encryptedDataList)) {
                throw new PGPException("Not a valid PGP encrypted message");
            }

            PGPPublicKeyEncryptedData pbe = null;
            PGPPrivateKey privateKey = null;

            Iterator<PGPEncryptedData> encryptedDataIterator = encryptedDataList.getEncryptedDataObjects();
            while (privateKey == null && encryptedDataIterator.hasNext()) {
                pbe = (PGPPublicKeyEncryptedData) encryptedDataIterator.next();
                privateKey = findPrivateKey(secretKeyRings, pbe.getKeyID(), PASSPHRASE.toCharArray());
            }

            if (privateKey == null || pbe == null) {
                throw new PGPException("Secret key for message not found or passphrase is incorrect.");
            }

            try (InputStream clear = pbe.getDataStream(
                    new JcePublicKeyDataDecryptorFactoryBuilder()
                            .setProvider(BouncyCastleProvider.PROVIDER_NAME)
                            .build(privateKey))) {

                PGPObjectFactory plainFactory = new PGPObjectFactory(clear, new JcaKeyFingerprintCalculator());
                Object message = plainFactory.nextObject();

                if (message instanceof PGPCompressedData compressedData) {
                    plainFactory = new PGPObjectFactory(compressedData.getDataStream(), new JcaKeyFingerprintCalculator());
                    message = plainFactory.nextObject();
                }

                ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

                // Skip one-pass signature header (signed+encrypted messages)
                if (message instanceof PGPOnePassSignatureList) {
                    message = plainFactory.nextObject();
                }
                if (message instanceof PGPLiteralData literalData) {
                    try (InputStream literalStream = literalData.getInputStream()) {
                        byte[] buffer = new byte[4096];
                        int bytesRead;
                        while ((bytesRead = literalStream.read(buffer)) != -1) {
                            outputStream.write(buffer, 0, bytesRead);
                        }
                    }
                } else {
                    throw new PGPException("Unexpected message type: " + message.getClass().getName());
                }

                if (pbe.isIntegrityProtected() && !pbe.verify()) {
                    log.warn("Message integrity check failed for file: {}", encryptedFile.getOriginalFilename());
                    throw new PGPException("Message integrity check failed.");
                }

                decryptedBytes = outputStream.toByteArray();
            }
        }

        // Resolve target directory – fall back to system temp if blank
        Path targetDir = (sourceDirectory != null && !sourceDirectory.isBlank())
                ? Paths.get(sourceDirectory)
                : Paths.get(System.getProperty("java.io.tmpdir"));
        Files.createDirectories(targetDir);

        List<String> savedPaths = new ArrayList<>();

        if (isZip(decryptedBytes)) {
            // ── ZIP: extract directly into targetDir ─────────────────────────────
            // The ZIP already contains its own root folder (e.g. 04.03.2026-Afternoon/)
            // so we must NOT create an extra subfolder — just extract as-is.
            log.info("Decrypted content is a ZIP archive – extracting into: {}", targetDir);

            try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(decryptedBytes))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    // Resolve inside targetDir, prevent path-traversal
                    Path outPath = targetDir.resolve(entry.getName()).normalize();
                    if (!outPath.startsWith(targetDir)) {
                        log.warn("Skipping unsafe ZIP entry: {}", entry.getName());
                        zis.closeEntry();
                        continue;
                    }
                    if (entry.isDirectory()) {
                        Files.createDirectories(outPath);
                        zis.closeEntry();
                        continue;
                    }
                    Files.createDirectories(outPath.getParent());
                    try (OutputStream fos = Files.newOutputStream(outPath)) {
                        byte[] buf = new byte[4096];
                        int len;
                        while ((len = zis.read(buf)) != -1) {
                            fos.write(buf, 0, len);
                        }
                    }
                    zis.closeEntry();
                    savedPaths.add(outPath.toAbsolutePath().toString());
                    log.info("Extracted: {}", outPath.toAbsolutePath());
                }
            }
        } else {
            // ── Plain file: derive name from original filename ───────────────────
            String originalFilename = encryptedFile.getOriginalFilename() != null
                    ? encryptedFile.getOriginalFilename()
                    : "decrypted_file";
            String outputFilename = originalFilename
                    .replaceAll("(?i)\\.pgp$", "")
                    .replaceAll("(?i)\\.gpg$", "");
            if (outputFilename.equals(originalFilename)) {
                outputFilename = "decrypted_" + originalFilename;
            }
            Path outputPath = targetDir.resolve(outputFilename);
            Files.write(outputPath, decryptedBytes);
            savedPaths.add(outputPath.toAbsolutePath().toString());
            log.info("GPG decryption successful. Decrypted file saved to: {}", outputPath.toAbsolutePath());
        }

        return savedPaths;
    }

    /** Returns true when the first two bytes match the ZIP magic number (PK). */
    private boolean isZip(byte[] data) {
        return data.length > 3 && data[0] == 0x50 && data[1] == 0x4B;
    }

    private PGPPrivateKey findPrivateKey(PGPSecretKeyRingCollection keyRings, long keyID, char[] passphrase)
            throws PGPException {
        PGPSecretKey secretKey = keyRings.getSecretKey(keyID);
        if (secretKey == null) {
            return null;
        }
        return secretKey.extractPrivateKey(
                new JcePBESecretKeyDecryptorBuilder()
                        .setProvider(BouncyCastleProvider.PROVIDER_NAME)
                        .build(passphrase)
        );
    }
}

