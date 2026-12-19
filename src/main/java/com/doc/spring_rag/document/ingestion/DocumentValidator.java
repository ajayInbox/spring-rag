package com.doc.spring_rag.document.ingestion;

import com.doc.spring_rag.common.LogUtils;
import com.doc.spring_rag.document.LimitProperties;
import com.doc.spring_rag.document.SourceType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.tika.Tika;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Component
@RequiredArgsConstructor
@Slf4j
public class DocumentValidator {

    private final LimitProperties limitProperties;
    private final Tika tika = new Tika();

    public record ValidatedUpload(
            SourceType sourceType,
            String mimeType,
            long sizeBytes,
            String checkSumSha256
    ){}

    public ValidatedUpload validate(MultipartFile file) {
        String safeName = LogUtils.sanitize(file.getOriginalFilename());

        if(file.isEmpty()){
            log.warn("Upload validation failed: empty file fileName={}", safeName);
            throw new IllegalArgumentException("File is empty");
        }

        if(file.getSize()>limitProperties.maxFileBytes()){
            log.warn("Upload validation failed: file too large fileName={} sizeBytes={} maxFileBytes={}",
                    safeName, file.getSize(), limitProperties.maxFileBytes());
            throw new IllegalArgumentException("File is too large");
        }

        if(!"Pdf".equalsIgnoreCase(extensionOf(file.getOriginalFilename()))){
            log.warn("Upload validation failed: unsupported extension fileName={}", safeName);
            throw new IllegalArgumentException("File is not pdf");
        }

        String mimeType = tika.detect(file.getOriginalFilename());
        if(!"application/pdf".equalsIgnoreCase(mimeType)){
            log.warn("Upload validation failed: MIME mismatch fileName={} detectedMime={}", safeName, mimeType);
            throw new IllegalArgumentException("File's content doesn't match with extension");
        }

        assertReadablePdf(file);
        String checkSum = sha256(file);

        log.debug("Upload validated fileName={} sizeBytes={} mimeType={} sha256Prefix={}",
                safeName, file.getSize(), mimeType, LogUtils.shortHash(checkSum));

        return new ValidatedUpload(
                SourceType.PDF,
                mimeType,
                file.getSize(),
                checkSum
        );
    }

    private String extensionOf(String fileName) {
        if(fileName==null || !fileName.contains(".")){
            return "";
        }
        return fileName.substring(fileName.lastIndexOf(".")+1);
    }

    private String detectMimeType(MultipartFile file) {
        try(InputStream in = file.getInputStream()) {
            return tika.detect(in, file.getOriginalFilename());
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private void assertReadablePdf(MultipartFile file){
        String safeName = LogUtils.sanitize(file.getOriginalFilename());
        try {
            byte[] bytes = file.getBytes();
            try(PDDocument document = Loader.loadPDF(bytes)) {
                if(document.isEncrypted()){
                    log.warn("Upload validation failed: encrypted PDF fileName={}", safeName);
                    throw new IllegalStateException("Encrypted PDF is not supported");
                }
                if(document.getNumberOfPages()>limitProperties.maxPdfPages()){
                    log.warn("Upload validation failed: PDF exceeds max pages fileName={} pages={} maxPages={}",
                            safeName, document.getNumberOfPages(), limitProperties.maxPdfPages());
                    throw new IllegalStateException("PDF is too large");
                }
            } catch (IOException | IllegalStateException e) {
                log.warn("Upload validation failed: unreadable PDF fileName={} reason={}", safeName, e.getMessage());
                throw new RuntimeException(e);
            }
        } catch (IOException e) {
            log.error("Upload validation failed: IO error reading file bytes fileName={}", safeName, e);
            throw new RuntimeException(e);
        }
    }

    private String sha256(MultipartFile file){
        try(InputStream in = file.getInputStream()){

            MessageDigest digest = MessageDigest.getInstance("SHA-256");

            try(DigestInputStream digestInputStream = new DigestInputStream(in, digest)){

                digestInputStream.transferTo(
                        OutputStream.nullOutputStream()
                );
            } catch (IOException e) {
                throw new RuntimeException(e);
            }

            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }
}
