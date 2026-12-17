package com.doc.spring_rag.document.extract;

public record ExtractionResult(
        String text,
        int pageCount,
        int charCount
) {

    public static ExtractionResult of(String text, int pageCount) {
        return new ExtractionResult(text, pageCount, text.length());
    }
}
