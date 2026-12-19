package com.doc.spring_rag.ai.chunk;

import com.doc.spring_rag.ai.token.TokenCounter;
import com.doc.spring_rag.common.LogUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class PdfChunker implements Chunker {

    private final TokenCounter tokenCounter;
    private static final int TARGET_CHUNKS_TOKEN = 500;
    private static final int MIN_CHUNK_SIZE_CHARS = 200;
    private final TokenTextSplitter tokenTextSplitter = TokenTextSplitter.builder()
            .withChunkSize(TARGET_CHUNKS_TOKEN)
            .withMinChunkSizeChars(MIN_CHUNK_SIZE_CHARS)
            .build();

    @Override
    public List<Chunk> chunk(String extractedText) {
        long startNanos = System.nanoTime();
        List<Chunk> chunks = new ArrayList<>();
        String[] pages = extractedText.split("\f");

        int pageOffset = 0;
        int chunkIndex = 0;

        for(int p=0; p<pages.length;p++){
            String pageText = pages[p];
            chunkIndex = chunkPage(
                    pageText,
                    pageOffset,
                    p+1,
                    chunkIndex,
                    chunks
            );
            pageOffset += pageText.length()+1;

        }
        log.debug("Chunked PDF text pages={} chars={} chunkCount={} durationMs={}",
                pages.length, extractedText.length(), chunks.size(), LogUtils.elapsedMs(startNanos));
        return chunks;
    }

    private int chunkPage(
            String pageText,
            int pageOffset,
            int pageNumber,
            int chunkIndex,
            List<Chunk> chunks
    ){
        if(pageText.isEmpty()){
            return chunkIndex;
        }

        int cursor = 0;

        Document document = new Document(pageText);
        List<Document> newChunks = tokenTextSplitter.split(document);

        for(Document nc : newChunks){
            String chunkText = nc.getText();
            int start = pageText.indexOf(chunkText, cursor);
            if(start < 0){
                log.error("Chunk offset mismatch page={} chunkIndex={} chunkLength={}",
                        pageNumber, chunkIndex, chunkText.length());
                throw new IllegalStateException("Page " + pageNumber + " does not contain chunk " + chunkText);
            }
            int end = start + chunkText.length();
            Chunk chunk = new Chunk(
                    chunkIndex++,
                    chunkText,
                    tokenCounter.countToken(chunkText),
                    pageOffset+start,
                    pageOffset+end,
                    pageNumber

            );
            chunks.add(chunk);
            cursor = end;
        }
        return chunkIndex;
    }
}
