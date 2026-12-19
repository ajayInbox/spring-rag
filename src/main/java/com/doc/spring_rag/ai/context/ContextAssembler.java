package com.doc.spring_rag.ai.context;

import com.doc.spring_rag.ai.chunk.RetrievedChunk;
import com.doc.spring_rag.ai.token.TokenCounter;
import com.doc.spring_rag.config.ChatModelProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ContextAssembler {

    private final ChatModelProperties chatModelProperties;
    private final TokenCounter tokenCounter;
    private static final int HEADER_TOKEN_ALLOWANCE = 16;

    public PromptContext assemble(
            String questions,
            List<RetrievedChunk> chunks,
            int historyTokens
    ){
        int considered = chunks == null ? 0 : chunks.size();
        if(considered == 0){
            log.debug("Context assembly found no chunks to consider historyTokens={}", historyTokens);
            return PromptContext.noEvidence(considered);
        }
        List<RetrievedChunk> usableChunks = chunks.stream().filter(c -> c.score() >= chatModelProperties.minEvidenceScore())
                .sorted(Comparator.comparingDouble(RetrievedChunk::score).reversed())
                .toList();

        if(usableChunks.isEmpty()){
            log.debug("Context assembly filtered out all chunks considered={} minEvidenceScore={}",
                    considered, chatModelProperties.minEvidenceScore());
            return PromptContext.noEvidence(considered);
        }

        int budget = availableTokens(questions, historyTokens);

        List<RetrievedChunk> admitted = admitWithBudget(usableChunks, budget);

        if(admitted.isEmpty()){
            log.warn("Context assembly could not fit any chunk within budget considered={} usable={} budget={} historyTokens={}",
                    considered, usableChunks.size(), budget, historyTokens);
            throw new RuntimeException("This conversation has grown too long. start new chat to continue");
        }
        List<RetrievedChunk> ordered = admitted.stream()
                .sorted(Comparator.comparing(RetrievedChunk::documentId)
                        .thenComparing(RetrievedChunk::chunkIndex))
                .toList();
        PromptContext context = render(ordered, considered-ordered.size());
        log.debug("Context assembled considered={} usable={} admitted={} omitted={} budget={} tokensUsed={} historyTokens={} grounded={}",
                considered, usableChunks.size(), admitted.size(), context.chunksOmitted(),
                budget, context.tokensUsed(), historyTokens, context.grounded());
        return context;
    }

    private PromptContext render(List<RetrievedChunk> chunks, int omitted){

        StringBuilder sb = new StringBuilder();
        List<Citation> citations = new ArrayList<>(chunks.size());

        for(int i=0; i<chunks.size(); i++){
            RetrievedChunk chunk = chunks.get(i);
            int marker = i+1;

            if(i>0){
                sb.append("\n\n");
            }
            sb.append("[").append(marker).append("] ( document ")
                    .append(shortId(chunk))
                    .append(chunk.pageNumber()!=null ? ", page "+chunk.pageNumber() : "")
                    .append(")\n")
                    .append(chunk.content());

            citations.add(Citation.from(marker, chunk));
        }

        String rendered = sb.toString();
        int tokensUsed = tokenCounter.countToken(rendered);
        return new PromptContext(
                rendered,
                citations,
                tokensUsed,
                chunks.size()+omitted,
                omitted,
                true
        );
    }

    private String shortId(RetrievedChunk chunk) {
        return chunk.documentId().toString().substring(0,8);
    }

    private List<RetrievedChunk> admitWithBudget(List<RetrievedChunk> usableChunks, int budget) {
        List<RetrievedChunk> admitted = new ArrayList<>();
        int spent = 0;

        for (RetrievedChunk chunk : usableChunks) {
            int cost = tokenCounter.countToken(chunk.content())
                    + HEADER_TOKEN_ALLOWANCE;

            if(spent+cost > budget){
                continue;
            }
            spent += cost;
            admitted.add(chunk);
        }

        return admitted;
    }

    private int availableTokens(String questions, int historyTokens) {
        int budget = chatModelProperties.contextWindow()
                - chatModelProperties.maxOutputTokens()
                - chatModelProperties.systemPromptReserve()
                - tokenCounter.countToken(questions)
                - Math.min(historyTokens, chatModelProperties.historyBudget());
        if(budget <= 0){
            log.warn("Context window budget exhausted computedBudget={} contextWindow={} maxOutput={} systemReserve={} historyTokens={}",
                    budget, chatModelProperties.contextWindow(), chatModelProperties.maxOutputTokens(),
                    chatModelProperties.systemPromptReserve(), historyTokens);
            throw new RuntimeException("This conversation has grown more than reserved");
        }
        return budget;
    }
}
