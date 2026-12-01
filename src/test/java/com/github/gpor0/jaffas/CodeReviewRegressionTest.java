package com.github.gpor0.jaffas;

import com.github.gpor0.jaffas.endpoints.model.Token;
import com.github.gpor0.jaffas.exceptions.UnauthorizedException;
import com.github.gpor0.jaffas.generators.IdGenerator;
import com.github.gpor0.jaffas.rest.R;
import com.github.gpor0.jaffas.security.SecurityTestAccess;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class CodeReviewRegressionTest {

    @Test
    public void snakeToCamelCaseShouldTolerateEmptyParts() {
        assertEquals("fkOrderItem", R.snakeToCamelCase("FK__ORDER_ITEM"));
        assertEquals("abc", R.snakeToCamelCase("_abc"));
        assertEquals("", R.snakeToCamelCase(""));
        assertEquals("orderItem", R.snakeToCamelCase("order_item"));
    }

    @Test
    public void idGeneratorShouldHandleRegexCharactersInAlphabet() {
        IdGenerator generator = new IdGenerator(8, "abcdefghijk.+*?$^|()[]{}\\ABCDEFGHIJK0123456789");
        for (long n = 0; n < 2000; n++) {
            String hash = generator.encrypt(n);
            assertArrayEquals(new long[]{n}, generator.decrypt(hash), "round trip failed for " + n + " -> " + hash);
        }
    }

    @Test
    public void idGeneratorShouldRoundTripLargeNumbers() {
        IdGenerator generator = new IdGenerator(10);
        long big = (1L << 60) + 12345;
        assertArrayEquals(new long[]{big}, generator.decrypt(generator.encrypt(big)));
    }

    @Test
    public void idGeneratorShouldRejectNegativeNumbers() {
        assertThrows(IllegalArgumentException.class, () -> new IdGenerator(10).encrypt(-1));
    }

    @Test
    public void scopesShouldParseArrayOrSpaceDelimitedString() {
        assertEquals(Set.of("a:read", "b:write"), SecurityTestAccess.parseScopes(List.of("\"a:read\"", "b:write")));
        assertEquals(Set.of("a:read", "b:write"), SecurityTestAccess.parseScopes("a:read  b:write"));
        assertEquals(Set.of(), SecurityTestAccess.parseScopes(null));
    }

    @Test
    public void malformedUserIdClaimIsUnauthorized() {
        assertThrows(UnauthorizedException.class,
                () -> SecurityTestAccess.mapToken("sub", Set.of(), Map.of("userId", "not-a-uuid")));
    }

    @Test
    public void tokenToStringMustNotLeakAccessToken() {
        Token token = new Token();
        token.setAccessToken("super-secret");
        assertFalse(token.toString().contains("super-secret"));
    }
}
