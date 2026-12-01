package com.github.gpor0.jaffas.security;

import java.util.Map;
import java.util.Set;

/**
 * Exposes package-private security helpers to tests in other packages.
 */
public final class SecurityTestAccess {

    private SecurityTestAccess() {
    }

    public static Set<String> parseScopes(Object claim) {
        return BaseSecurityFilter.parseScopes(claim);
    }

    public static BaseSecurityFilter.AccessToken mapToken(String subject, Set<String> scopes, Map<String, Object> ext) {
        return BaseSecurityFilter.mapToAccessTokenData(subject, scopes, ext);
    }
}
