package com.doc.spring_rag.ai.context;

import java.util.List;

public record PromptContext(
        String text,
        List<Citation> citations,
        int tokensUsed,
        int chunksConsidered,
        int chunksOmitted,
        boolean grounded
) {

    public static PromptContext noEvidence(int chunksConsidered){
        return new PromptContext(
                "",
                List.of(),
                0,
                chunksConsidered,
                chunksConsidered,
                false
        );
    }

    public boolean truncated(){
        return chunksOmitted > 0;
    }
}
