package com.github.gpor0.jaffas.security;

import com.github.gpor0.jaffas.exceptions.ForbiddenException;
import com.github.gpor0.jaffas.exceptions.UnauthorizedException;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.Extension;
import io.swagger.annotations.ExtensionProperty;
import org.eclipse.microprofile.jwt.JsonWebToken;

import jakarta.enterprise.inject.spi.CDI;
import java.net.URI;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.github.gpor0.jaffas.context.AbstractRequestContextProxy.SYSTEM_UID;
import static com.github.gpor0.jaffas.security.Security.SCOPE_WILDCARD;

/**
 * This class is meant to be shared among all microservices.
 * <p>
 * It contains security logic
 */
public abstract class BaseSecurityFilter {

    private static final Logger LOG = Logger.getLogger(BaseSecurityFilter.class.getName());

    //keyed by the annotation itself: resource names are not guaranteed to be unique across resource classes
    private static final Map<ApiOperation, Set<String>> METHOD_SCOPE_CACHE = new ConcurrentHashMap<>();

    public static AccessToken mapToAccessTokenData(String subject, Set<String> scopes, Map<String, Object> extClaims) {

        if (subject == null) {
            return null;
        }
        if (extClaims == null) {
            //tokens are not required to carry the custom "ext" claim
            extClaims = Map.of();
        }

        final UUID parsedUserId = parseUuidClaim("userId", extClaims.get("userId"));
        final UUID userId = parsedUserId == null ? SYSTEM_UID : parsedUserId;

        //admin user and client application does not have tenant set
        final UUID tenantId = parseUuidClaim("tenantId", extClaims.get("tenantId"));

        final Object rolesClaim = extClaims.get("roles");
        Set<String> roles = null;
        if (rolesClaim != null) {
            if (rolesClaim instanceof List) {
                roles = ((List<Object>) rolesClaim).stream().map(o -> o.toString().replace("\"", "")).collect(Collectors.toSet());
            }
        }

        final AccessToken accessToken = new AccessToken();
        accessToken.setSubject(subject);
        accessToken.setUserId(userId);
        accessToken.setTenantId(tenantId);
        accessToken.setRoles(roles == null ? new HashSet<>() : roles);
        accessToken.setScopes(scopes);

        return accessToken;
    }

    /**
     * A malformed id claim is a bad token, not a bad request parameter (IllegalArgumentException would be mapped to 400).
     */
    private static UUID parseUuidClaim(String name, Object claim) {
        if (claim == null) {
            return null;
        }
        final String value = claim instanceof String ? (String) claim : claim.toString().replace("\"", "");
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new UnauthorizedException("errors.invalidToken", new IllegalArgumentException("Invalid " + name + " claim", e));
        }
    }

    /**
     * The "scp" claim is usually an array, but some providers issue it as a space delimited string (like "scope").
     */
    static Set<String> parseScopes(Object scopeClaim) {
        if (scopeClaim == null) {
            return Set.of();
        }
        final Stream<String> scopes;
        if (scopeClaim instanceof Collection) {
            scopes = ((Collection<?>) scopeClaim).stream().map(String::valueOf);
        } else {
            scopes = Stream.of(String.valueOf(scopeClaim).replace("\"", "").split("\\s+"));
        }
        return scopes.map(e -> e.replace("\"", "")).filter(Predicate.not(String::isBlank)).collect(Collectors.toSet());
    }

    protected static void verifyMethodAccess(String resourceName, Set<String> tokenScopes, Set<String> methodScopes) {

        if (methodScopes.isEmpty()) {
            LOG.fine(() -> "Method " + resourceName + " does not require security grants");
            return;
        }

        if (tokenScopes.contains(SCOPE_WILDCARD)) {
            LOG.fine(() -> "Found wildcard scope, token scopes: " + tokenScopes + ", method scopes: " + methodScopes);
        } else if (tokenScopes.stream().anyMatch(methodScopes::contains)) {
            LOG.fine(() -> "Found scope, token scopes: " + tokenScopes + ", method scopes: " + methodScopes);
        } else {
            LOG.info(() -> "No scope match for operation " + resourceName + ". Required: " + methodScopes + " Found: " + tokenScopes);
            throw new ForbiddenException("errors.insufficientPrivileges", methodScopes);
        }
    }

    /**
     * This method check if http operation requires scope.
     * <p>
     * Returns Access token data or null when operation does not require scope
     * <p>
     * It throws
     * - Unauthorized exception if provided token is not valid
     * - Forbidden exception if token is valid but does not contain required operation scope
     *
     * @param httpMethod
     * @param requestUri
     * @param operation
     * @return
     */
    public AccessToken authenticate(String httpMethod, URI requestUri, String resourceName, ApiOperation operation) {
        //pass through OPTIONS calls.
        if ("OPTIONS".equals(httpMethod)) {
            return null;
        }

        String path = requestUri == null ? null : requestUri.getPath();

        if (operation == null) {
            LOG.fine(() -> "URL " + path + " does not require security");
            return null;
        }

        final Set<String> methodScopeSet = METHOD_SCOPE_CACHE.computeIfAbsent(operation, BaseSecurityFilter::methodScopes);

        final JsonWebToken jsonWebToken = CDI.current().select(JsonWebToken.class).get();

        //MP-JWT injects a non-null, empty token for anonymous calls, so check the raw token too
        if (jsonWebToken == null || jsonWebToken.getRawToken() == null) {
            //public call with no token: missing credentials are 401, not 403
            if (!methodScopeSet.isEmpty()) {
                LOG.info(() -> "Anonymous call to protected operation " + resourceName);
                throw new UnauthorizedException("errors.unauthorized");
            }
            return null;
        }
        final String subject = jsonWebToken.getSubject();
        final Map<String, Object> tokenExtClaims = jsonWebToken.getClaim("ext");

        final Set<String> tokenScopeSet = parseScopes(jsonWebToken.getClaim("scp"));
        verifyMethodAccess(resourceName, tokenScopeSet, methodScopeSet);

        final AccessToken accessToken = mapToAccessTokenData(subject, tokenScopeSet, tokenExtClaims);

        LOG.fine(() -> "Data access granted to " + (accessToken == null ? null : accessToken.getUserId()));
        return accessToken;
    }

    static Set<String> methodScopes(ApiOperation operation) {
        for (Extension extension : operation.extensions()) {
            if ("x-security".equals(extension.name())) {
                return Stream.of(extension.properties()).map(ExtensionProperty::name)
                        .filter(Objects::nonNull).filter(Predicate.not(String::isBlank))
                        .collect(Collectors.toUnmodifiableSet());
            }
        }
        return Set.of();
    }

    public static class AccessToken {
        private String subject;
        private UUID userId;
        private UUID tenantId;
        private Set<String> roles;
        private Set<String> scopes;

        public String getSubject() {
            return subject;
        }

        public void setSubject(String subject) {
            this.subject = subject;
        }

        public UUID getUserId() {
            return userId;
        }

        public void setUserId(UUID userId) {
            this.userId = userId;
        }

        public UUID getTenantId() {
            return tenantId;
        }

        public void setTenantId(UUID tenantId) {
            this.tenantId = tenantId;
        }

        public Set<String> getRoles() {
            return roles;
        }

        public void setRoles(Set<String> roles) {
            this.roles = roles;
        }

        public Set<String> getScopes() {
            return scopes;
        }

        public void setScopes(Set<String> scopes) {
            this.scopes = scopes;
        }
    }

}
