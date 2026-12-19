package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.ai.context.PromptContext;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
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

        String userMessage = """
                Sources:
                %s
                
                Questions: %s
                """.formatted(context.text(), questions);

        return clientBuilder.build()
                .prompt()
                .system(SYSTEM_PROMPT)
                .messages(messageHistory)
                .user(userMessage)
                .call().content();
    }
}
