package com.doc.spring_rag.document.extract;

import com.doc.spring_rag.common.LogUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

@Component
@Slf4j
public class PdfTextExtractor {

    public ExtractionResult extract(InputStream inputStream){
        long startNanos = System.nanoTime();

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        try {
            inputStream.transferTo(outputStream);
        } catch (IOException e) {
            log.error("Failed reading PDF stream for text extraction", e);
            throw new RuntimeException(e);
        }
        byte[] bytes = outputStream.toByteArray();

        try(PDDocument document =Loader.loadPDF(bytes)){

            if(document.isEncrypted()){
                log.warn("PDF extraction rejected: encrypted document sizeBytes={}", bytes.length);
                throw new RuntimeException("Encrypted PDF is not supported");
            }

            int pageCount = document.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();

            StringBuilder text = new StringBuilder();

            for(int page=1;page<=pageCount;page++){
                if(page>1){
                    text.append("\f");
                }
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                text.append(stripper.getText(document));
            }

            ExtractionResult result = ExtractionResult.of(text.toString(), pageCount);
            log.info("Extracted PDF text pages={} chars={} sizeBytes={} durationMs={}",
                    result.pageCount(), result.charCount(), bytes.length, LogUtils.elapsedMs(startNanos));
            return result;

        } catch (IOException e) {
            log.error("PDF text extraction failed sizeBytes={} durationMs={}",
                    bytes.length, LogUtils.elapsedMs(startNanos), e);
            throw new RuntimeException(e);
        }
    }
}
