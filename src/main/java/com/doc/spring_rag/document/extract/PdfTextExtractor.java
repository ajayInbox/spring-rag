package com.doc.spring_rag.document.extract;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

@Component
public class PdfTextExtractor {

    public ExtractionResult extract(InputStream inputStream){

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        try {
            inputStream.transferTo(outputStream);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        byte[] bytes = outputStream.toByteArray();

        try(PDDocument document =Loader.loadPDF(bytes)){

            if(document.isEncrypted()){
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

            return ExtractionResult.of(text.toString(), pageCount);

        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
