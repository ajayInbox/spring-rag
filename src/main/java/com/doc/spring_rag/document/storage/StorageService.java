package com.doc.spring_rag.document.storage;

import java.io.InputStream;
import java.time.Duration;

public interface StorageService {

    void put(String key, InputStream data, long contentLength, String contentType);

    InputStream get(String key);

    String getAsString(String key);

    PreSignedUrl presignUrl(String key, Duration duration);

    void delete(String key);

    boolean exists(String key);
}
