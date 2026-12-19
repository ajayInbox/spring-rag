package com.doc.spring_rag.document.storage;

import com.doc.spring_rag.config.StorageProperties;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.regex.Pattern;

@Component
public class StorageKeyFactory {

    private static final Pattern UNSAFE_CHARS = Pattern.compile("[^a-zA-Z0-9._-]");
    private static final int MAX_FILE_NAME_LENGTH = 120;
    private String keyPrefix = "";

    public StorageKeyFactory(StorageProperties storageProperties) {
        if (storageProperties.keyPrefix() != null && !storageProperties.keyPrefix().isBlank()) {
            this.keyPrefix = storageProperties.keyPrefix().endsWith("/") ? storageProperties.keyPrefix() : storageProperties.keyPrefix() + "/";
        }
    }

    public String documentPrefix(UUID workspaceId, UUID documentId){
        return this.keyPrefix
                + "w/" + workspaceId.toString()
                + "/d/" + documentId.toString()
                + "/";
    }

    public String originalKey(UUID workspaceId, UUID documentId, String fileName){
        return documentPrefix(workspaceId, documentId)
                + "original/" + sanitized(fileName);
    }

    public String extractedKey(UUID workspaceId, UUID documentId){
        return documentPrefix(workspaceId, documentId)
                + "derived/extracted.txt";
    }

    private String sanitized(String fileName) {
        if(fileName==null || fileName.isBlank()){
            return "file";
        }
        String cleaned = UNSAFE_CHARS.matcher(fileName).replaceAll("_");
        return cleaned.length() > MAX_FILE_NAME_LENGTH ? cleaned.substring(0, MAX_FILE_NAME_LENGTH) : cleaned;
    }

}
