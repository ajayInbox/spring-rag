package com.doc.spring_rag.ai.token;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import org.springframework.stereotype.Component;

@Component
public class TokenCounter {

    private final Encoding encoding;

    public TokenCounter(){
        this.encoding = Encodings.newDefaultEncodingRegistry()
                .getEncoding(EncodingType.O200K_BASE);
    }

    public int countToken(String text){
        if(text == null || text.isEmpty()){
            return 0;
        }
        return encoding.countTokens(text);
    }
}
