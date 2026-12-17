package com.doc.spring_rag.ai.chunk;

import java.util.List;

public interface Chunker {

    List<Chunk> chunk(String extractedText);
}
