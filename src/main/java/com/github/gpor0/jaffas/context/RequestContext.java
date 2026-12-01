package com.github.gpor0.jaffas.context;

import jakarta.enterprise.context.RequestScoped;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.UriInfo;
import java.util.*;

@RequestScoped
public class RequestContext {

    private MultivaluedMap<String, String> queryParameters;
    private HttpHeaders headers;
    private Optional<UUID> userId;
    private Set<String> scopes;
    private Set<String> roles;
    private String cid;

    public void init(final String cid, final UriInfo uriInfo, final UUID userId, final Set<String> roles, final Set<String> scopes, final HttpHeaders headers) {
        this.cid = cid;
        this.queryParameters = uriInfo == null ? null : uriInfo.getQueryParameters();
        this.headers = headers;
        this.userId = Optional.ofNullable(userId);
        this.roles = roles;
        this.scopes = scopes;
    }

    /**
     * @return true once {@link #init} was called for the current request
     */
    public boolean isInitialized() {
        return userId != null;
    }

    /**
     * @return null when the context was not initialized, otherwise the (possibly empty) user id
     */
    public Optional<UUID> getUserId() {
        return userId;
    }

    public Set<String> getRoles() {
        return roles == null ? Set.of() : roles;
    }

    public boolean hasRole(String role) {
        return getRoles().contains(role);
    }

    public Set<String> getScopes() {
        return scopes == null ? Set.of() : scopes;
    }

    public boolean hasScope(String scope) {
        return getScopes().contains(scope);
    }

    public String getCid() {
        return cid;
    }

    public Optional<Boolean> hasRel(String rel) {
        List<String> param = queryParameters == null ? null : queryParameters.get("rel");
        if (param != null && (param.contains(rel) || param.contains("*"))) {
            return Optional.of(true);
        }
        return Optional.empty();
    }

    public Optional<String> getQueryParamValue(String paramName) {
        List<String> param = queryParameters == null ? null : queryParameters.get(paramName);
        return param == null || param.size() < 1 ? Optional.empty() : Optional.of(param.get(0));
    }

    public List<String> getQueryParamValues(String paramName) {
        List<String> param = queryParameters == null ? null : queryParameters.get(paramName);
        //never null, consistent with AbstractRequestContextProxy outside of a request
        return param == null ? List.of() : param;
    }

    public Locale acceptableLocale() {

        if (headers == null) {
            return null;
        }

        List<Locale> acceptableLanguages = headers.getAcceptableLanguages();

        return acceptableLanguages.stream().findFirst().orElse(null);
    }

    public Optional<String> language() {

        if (headers == null) {
            return Optional.empty();
        }

        final Locale acceptableLocale = acceptableLocale();

        return acceptableLocale == null ? Optional.empty() : Optional.of(acceptableLocale.getLanguage());
    }
}
