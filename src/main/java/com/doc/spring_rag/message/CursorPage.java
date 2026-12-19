package com.doc.spring_rag.message;

import java.util.List;

public record CursorPage<T>(
        List<T> items,
        Long nextCursor,
        boolean hasMore
) {
}
