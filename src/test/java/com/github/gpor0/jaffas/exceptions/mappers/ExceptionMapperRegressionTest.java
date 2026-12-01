package com.github.gpor0.jaffas.exceptions.mappers;

import org.jooq.exception.DataAccessException;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.github.gpor0.jaffas.exceptions.mappers.BaseExceptionMapper.HIDDEN_HEADER_VALUE;
import static org.junit.jupiter.api.Assertions.*;

public class ExceptionMapperRegressionTest {

    @Test
    public void shouldMaskCredentialsRegardlessOfHeaderCase() {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        headers.put("authorization", List.of("Bearer secret-token"));
        headers.put("Proxy-Authorization", List.of("Basic abc"));
        headers.put("COOKIE", List.of("session=abc"));
        headers.put("x-forwarded-for", List.of("10.0.0.1", "10.0.0.2"));
        headers.put("Accept", List.of("application/json"));

        Map<String, String> sanitized = BaseExceptionMapper.sanitizeHeaders(headers);

        assertEquals(HIDDEN_HEADER_VALUE, sanitized.get("Authorization"));
        assertEquals(HIDDEN_HEADER_VALUE, sanitized.get("proxy-authorization"));
        assertEquals(HIDDEN_HEADER_VALUE, sanitized.get("Cookie"));
        assertEquals("10.0.0.1,10.0.0.2", sanitized.get("X-Forwarded-For"));
        assertEquals("application/json", sanitized.get("Accept"));
        assertFalse(sanitized.toString().contains("secret-token"));
        assertFalse(sanitized.toString().contains("session=abc"));
    }

    @Test
    public void shouldMaskWhenHeaderAppearsInMultipleCases() {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        headers.put("authorization", List.of("Bearer one"));
        headers.put("Authorization", List.of("Bearer two"));
        assertEquals(Map.of("authorization", HIDDEN_HEADER_VALUE), Map.copyOf(BaseExceptionMapper.sanitizeHeaders(headers)));
    }

    @Test
    public void shouldReturnJsonBodyForWildcardAndJsonVariants() {
        assertTrue(BaseExceptionMapper.acceptsJson(List.of(jakarta.ws.rs.core.MediaType.WILDCARD_TYPE)));
        assertTrue(BaseExceptionMapper.acceptsJson(List.of()));
        assertTrue(BaseExceptionMapper.acceptsJson(List.of(new jakarta.ws.rs.core.MediaType("application", "problem+json"))));
        assertTrue(BaseExceptionMapper.acceptsJson(List.of(jakarta.ws.rs.core.MediaType.APPLICATION_JSON_TYPE)));
        assertFalse(BaseExceptionMapper.acceptsJson(List.of(jakarta.ws.rs.core.MediaType.TEXT_HTML_TYPE)));
    }

    @Test
    public void dataAccessExceptionWithoutMessageMustNotThrowNpe() {
        // a null message used to NPE before reaching the generic handler; we only check it gets past the message check
        DataAccessExceptionMapper mapper = new DataAccessExceptionMapper();
        Throwable thrown = assertThrows(Throwable.class, () -> mapper.toResponse(new DataAccessException(null)));
        assertFalse(thrown instanceof NullPointerException && thrown.getStackTrace()[0].getClassName().equals(DataAccessExceptionMapper.class.getName()),
                "NPE thrown from DataAccessExceptionMapper itself: " + thrown);
    }
}
