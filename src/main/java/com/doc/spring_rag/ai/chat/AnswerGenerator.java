package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.ai.context.PromptContext;
import com.doc.spring_rag.common.LogUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class AnswerGenerator {

    private static final String SYSTEM_PROMPT = """
            You are a research assistant answering questions about user's own documents.
            Answer using ONLY the numbered sources provided in the user's message.
            
            Rules:
                - Cite every claim with the matching marker, like [1] or [2].
                - If source do not contain the answer, say so plainly and stop. \
                Do not fill the gap from general knowledge.
                - If source only partialy answer the question, answer the part they cover \
                and say what is missing.
                - Do not invent citation markers. Only use markers that appear in sources.
                - Prefer the user's own wording over paraphrase when quoting.
            """;

    private final ChatClient.Builder clientBuilder;

    public String generate(String questions,
                           PromptContext context,
                           List<Message> messageHistory){
        long startNanos = System.nanoTime();
        String userMessage = """
                Sources:
                %s
                
                Questions: %s
                """.formatted(context.text(), questions);

        log.debug("Invoking LLM for grounded answer contextTokens={} citationCount={} historyMessages={} questionLength={}",
                context.tokensUsed(), context.citations().size(), messageHistory.size(), questions.length());
        try {
            String response = clientBuilder.build()
                    .prompt()
                    .system(SYSTEM_PROMPT)
                    .messages(messageHistory)
                    .user(userMessage)
                    .call().content();
            log.info("LLM call completed contextTokens={} citationCount={} historyMessages={} responseLength={} durationMs={}",
                    context.tokensUsed(), context.citations().size(), messageHistory.size(),
                    response == null ? 0 : response.length(), LogUtils.elapsedMs(startNanos));
            return response;
        } catch (RuntimeException ex) {
            log.error("LLM call failed contextTokens={} citationCount={} historyMessages={} durationMs={}",
                    context.tokensUsed(), context.citations().size(), messageHistory.size(),
                    LogUtils.elapsedMs(startNanos), ex);
            throw ex;
        }
    }
}
