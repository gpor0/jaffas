package com.github.gpor0.jaffas.context;

import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.UriInfo;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.github.gpor0.jaffas.context.AbstractRequestContextProxy.PUBLIC_USER_UID;
import static com.github.gpor0.jaffas.context.AbstractRequestContextProxy.SYSTEM_UID;
import static com.github.gpor0.jaffas.security.Security.SCOPE_WILDCARD;
import static org.junit.jupiter.api.Assertions.*;

public class RequestContextRegressionTest {

    private static AbstractRequestContextProxy proxy(RequestContext ctx) {
        return new AbstractRequestContextProxy() {
            @Override
            protected RequestContext getRequestContext() {
                if (ctx == null) {
                    throw new ContextNotActiveException();
                }
                return ctx;
            }

            @Override
            public String getBasePath() {
                return "/";
            }
        };
    }

    private static UriInfo emptyUriInfo() {
        return (UriInfo) Proxy.newProxyInstance(UriInfo.class.getClassLoader(), new Class[]{UriInfo.class},
                (p, m, args) -> "getQueryParameters".equals(m.getName()) ? new MultivaluedHashMap<String, String>() : null);
    }

    @Test
    public void uninitializedRequestMustNotGetSystemPrivileges() {
        AbstractRequestContextProxy proxy = proxy(new RequestContext());
        assertEquals(PUBLIC_USER_UID, proxy.getId());
        assertEquals(Set.of(), proxy.getIamRoles());
        assertFalse(proxy.hasIamRole("admin"));
        assertFalse(proxy.hasScope(SCOPE_WILDCARD));
    }

    @Test
    public void noActiveRequestIsSystem() {
        AbstractRequestContextProxy proxy = proxy(null);
        assertEquals(SYSTEM_UID, proxy.getId());
        assertEquals(Set.of(SCOPE_WILDCARD), proxy.getIamRoles());
        assertTrue(proxy.hasIamRole("admin"));
    }

    @Test
    public void authenticatedUserKeepsOwnRoles() {
        UUID userId = UUID.randomUUID();
        RequestContext ctx = new RequestContext();
        ctx.init("cid", emptyUriInfo(), userId, Set.of("editor"), null, null);
        AbstractRequestContextProxy proxy = proxy(ctx);
        assertEquals(userId, proxy.getId());
        assertTrue(proxy.hasIamRole("editor"));
        assertFalse(proxy.hasIamRole("admin"));
        assertFalse(proxy.hasScope("a:b"), "null scopes must not throw");
    }

    @Test
    public void languageWithoutHeadersIsEmpty() {
        assertEquals(Optional.empty(), new RequestContext().language());
    }

    @Test
    public void uuidConstantsKeepTheirValues() {
        assertEquals(new UUID(0x000fa15eb00bbabeL, 0xe47500deadbeef00L), SYSTEM_UID);
        assertEquals(new UUID(0xdeadbeefdeadbeefL, 0xdead00beefdeadbeL), PUBLIC_USER_UID);
        assertEquals("000fa15e-b00b-babe-e475-00deadbeef00", SYSTEM_UID.toString());
        assertEquals("deadbeef-dead-beef-dead-00beefdeadbe", PUBLIC_USER_UID.toString());
    }
}
