package com.doc.spring_rag.common;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class TestController {

    private final EmbeddingModel embeddingModel;

    @GetMapping("/embedding")
    public ResponseEntity<?> embedding(@RequestParam("text") String text) {
        return ResponseEntity.ok(embeddingModel.embed(text));
    }
}
