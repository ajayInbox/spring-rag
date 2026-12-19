package com.doc.spring_rag.common;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
@Slf4j
public class TestController {

    private final EmbeddingModel embeddingModel;

    @GetMapping("/embedding")
    public ResponseEntity<?> embedding(@RequestParam("text") String text) {
        long startNanos = System.nanoTime();
        float[] vector = embeddingModel.embed(text);
        log.debug("Generated diagnostic embedding textLength={} dimensions={} durationMs={}",
                text.length(), vector.length, LogUtils.elapsedMs(startNanos));
        return ResponseEntity.ok(vector);
    }
}
