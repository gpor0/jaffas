package com.github.gpor0.jaffas.security;

import com.github.gpor0.jaffas.endpoints.model.SyncPermission;
import com.github.gpor0.jaffas.endpoints.model.SyncRole;
import com.github.gpor0.jaffas.endpoints.model.SyncRolePermissions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

import static com.github.gpor0.jaffas.context.AbstractRequestContextProxy.SYSTEM_UID;
import static org.junit.jupiter.api.Assertions.*;

public class SecurityRegressionTest {

    private static final String SCHEMES = """
            components:
              securitySchemes:
                apiKey:
                  type: apiKey
                  name: X-Key
                  in: header
                oauth:
                  type: oauth2
                  flows:
                    clientCredentials:
                      scopes:
                        admin: Admin role
            """;

    private static Security security(Security.ApplicationRole... roles) {
        return new Security() {
            @Override
            public String getApplicationName() {
                return "test";
            }

            @Override
            public List<ApplicationRole> getRoles() {
                return List.of(roles);
            }
        };
    }

    private static SyncRolePermissions read(Security security, String yaml, boolean useXSecurity) {
        return security.readYamlSecurity(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), useXSecurity);
    }

    private static Set<String> permissionsOf(SyncRolePermissions result, String role) {
        SyncRole syncRole = result.getRolePermissions().stream().filter(r -> role.equals(r.getName())).findFirst().orElseThrow();
        return syncRole.getPermissions() == null ? Set.of() : new HashSet<>(syncRole.getPermissions());
    }

    private static Map<String, String> permissionDescriptions(SyncRolePermissions result) {
        Map<String, String> map = new HashMap<>();
        result.getPermissions().forEach(p -> map.put(p.getName(), p.getDescription()));
        return map;
    }

    @Test
    public void shouldIgnorePathLevelParameters() {
        String yaml = SCHEMES + """
                paths:
                  /pets:
                    summary: Pets
                    parameters:
                      - name: x
                        in: query
                    get:
                      operationId: listPets
                      description: list
                      security:
                        - oauth: [admin, 'pet:read']
                """;
        SyncRolePermissions result = read(security(), yaml, false);
        assertEquals(Set.of("pet:read"), permissionsOf(result, "admin"));
    }

    @Test
    public void shouldKeepRolePermissionsFromSecurityWhenXSecurityIsMissing() {
        String yaml = SCHEMES + """
                paths:
                  /pets:
                    get:
                      operationId: listPets
                      description: list
                      security:
                        - oauth: [admin, 'pet:read']
                    post:
                      operationId: addPet
                      description: add
                      security:
                        - oauth: [admin]
                      x-security:
                        - 'pet:write': write pets
                """;
        SyncRolePermissions result = read(security(), yaml, true);
        // pet:read comes from GET, which has no x-security; it used to be dropped
        assertEquals(Set.of("pet:read", "pet:write"), permissionsOf(result, "admin"));
        assertEquals("write pets", permissionDescriptions(result).get("pet:write"));
    }

    @Test
    public void shouldAcceptXSecurityWithoutValue() {
        String yaml = SCHEMES + """
                paths:
                  /pets:
                    post:
                      operationId: addPet
                      description: add pet
                      security:
                        - oauth: [admin]
                      x-security:
                        - 'pet:write':
                        - admin:
                    delete:
                      operationId: deletePet
                      x-security:
                        - 'pet:delete':
                """;
        SyncRolePermissions result = read(security(), yaml, true);
        Map<String, String> descriptions = permissionDescriptions(result);
        assertEquals("add pet", descriptions.get("pet:write"));
        assertTrue(descriptions.containsKey("pet:delete"));
        assertFalse(descriptions.containsKey("admin"), "roles listed in x-security are not permissions");
        assertEquals(Set.of("pet:write"), permissionsOf(result, "admin"));
    }

    @Test
    public void shouldKeepPermissionsOfRolesDefinedInCode() {
        String yaml = SCHEMES + """
                paths:
                  /pets:
                    get:
                      operationId: listPets
                      description: list
                      security:
                        - oauth: [admin, 'pet:read']
                """;
        Security.ApplicationRole admin = new Security.ApplicationRole("admin", "Code admin").addPermission("pet:delete");
        SyncRolePermissions result = read(security(admin), yaml, false);

        assertEquals(Set.of("pet:read", "pet:delete"), permissionsOf(result, "admin"));
        assertEquals("Code admin", result.getRolePermissions().stream().filter(r -> "admin".equals(r.getName())).findFirst().orElseThrow().getDescription());
        assertEquals(Set.of("pet:delete"), admin.getPermissions(), "parsing must not mutate the caller's role");
        assertTrue(result.getPermissions().stream().map(SyncPermission::getName).collect(Collectors.toSet()).contains("pet:delete"));
    }

    @Test
    public void shouldMapTokenWithoutExtClaim() {
        BaseSecurityFilter.AccessToken token = BaseSecurityFilter.mapToAccessTokenData("client", Set.of("a:b"), null);
        assertNotNull(token);
        assertEquals(SYSTEM_UID, token.getUserId());
        assertNull(token.getTenantId());
        assertEquals(Set.of(), token.getRoles());
        assertEquals(Set.of("a:b"), token.getScopes());
    }

    @Test
    public void shouldStripOnlyTrailingTokenPath() {
        assertEquals("https://auth.example.com/tokens/realm", SecurityServiceBean.tokenBaseUrl("https://auth.example.com/tokens/realm/token"));
        assertEquals("https://auth.example.com/oauth2", SecurityServiceBean.tokenBaseUrl("https://auth.example.com/oauth2/token"));
        assertEquals("https://auth.example.com/oauth2", SecurityServiceBean.tokenBaseUrl("https://auth.example.com/oauth2"));
    }
}
