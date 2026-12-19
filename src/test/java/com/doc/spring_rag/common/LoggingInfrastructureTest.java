package com.doc.spring_rag.common;

import com.doc.spring_rag.config.AsyncLoggingConfig;
import com.doc.spring_rag.security.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoggingInfrastructureTest {

    @Test
    void logUtilsMasksEmailSanitizesAndShortensHash() {
        assertEquals("a***@example.com", LogUtils.maskEmail("alice@example.com"));
        assertEquals("<empty>", LogUtils.maskEmail("  "));
        assertEquals("***", LogUtils.maskEmail("not-an-email"));
        assertEquals("line1_line2_tab", LogUtils.sanitize("line1\rline2\ntab"));
        assertEquals("abcdef12", LogUtils.shortHash("abcdef1234567890"));
        assertEquals("", LogUtils.shortHash(null));
    }

    @Test
    void requestIdFilterSetsAndClearsMdcAndEchoesSanitizedRequestId() throws Exception {
        RequestIdFilter filter = new RequestIdFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/workspace");
        request.addHeader(RequestIdFilter.REQUEST_ID_HEADER, "req_custom\r\n123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<String> seenRequestId = new AtomicReference<>();
        MockFilterChain chain = new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                seenRequestId.set(MDC.get(RequestIdFilter.REQUEST_ID_ATTR));
                MDC.put(RequestIdFilter.USER_ID_MDC_KEY, "user-123");
                MDC.put(RequestIdFilter.WORKSPACE_ID_MDC_KEY, "ws-456");
                MDC.put(RequestIdFilter.DOCUMENT_ID_MDC_KEY, "doc-789");
            }
        };

        filter.doFilter(request, response, chain);

        assertEquals("req_custom123", seenRequestId.get());
        assertEquals("req_custom123", response.getHeader(RequestIdFilter.REQUEST_ID_HEADER));
        assertNull(MDC.get(RequestIdFilter.REQUEST_ID_ATTR));
        assertNull(MDC.get(RequestIdFilter.USER_ID_MDC_KEY));
        assertNull(MDC.get(RequestIdFilter.WORKSPACE_ID_MDC_KEY));
        assertNull(MDC.get(RequestIdFilter.DOCUMENT_ID_MDC_KEY));
    }

    @Test
    void asyncTaskDecoratorPropagatesAndRestoresMdc() throws Exception {
        TaskDecorator decorator = new AsyncLoggingConfig().mdcTaskDecorator();

        MDC.put(RequestIdFilter.REQUEST_ID_ATTR, "req_async01");
        MDC.put(RequestIdFilter.USER_ID_MDC_KEY, "user-async");
        AtomicReference<String> workerReqId = new AtomicReference<>();
        AtomicReference<String> workerUserId = new AtomicReference<>();
        Runnable decorated;
        try {
            decorated = decorator.decorate(() -> {
                workerReqId.set(MDC.get(RequestIdFilter.REQUEST_ID_ATTR));
                workerUserId.set(MDC.get(RequestIdFilter.USER_ID_MDC_KEY));
            });
        } finally {
            MDC.clear();
        }

        Thread worker = new Thread(() -> {
            MDC.put("preexisting", "keep-me");
            decorated.run();
            assertEquals("keep-me", MDC.get("preexisting"));
            assertNull(MDC.get(RequestIdFilter.REQUEST_ID_ATTR));
            assertNull(MDC.get(RequestIdFilter.USER_ID_MDC_KEY));
            MDC.clear();
        });
        worker.start();
        worker.join();

        assertEquals("req_async01", workerReqId.get());
        assertEquals("user-async", workerUserId.get());
        assertTrue(LogUtils.elapsedMs(System.nanoTime()) >= 0L);
    }
}
