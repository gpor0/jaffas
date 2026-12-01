package com.github.gpor0.jaffas.security;

import com.github.gpor0.jaffas.endpoints.model.SyncPermission;
import com.github.gpor0.jaffas.endpoints.model.SyncRole;
import com.github.gpor0.jaffas.endpoints.model.SyncRolePermissions;
import com.github.gpor0.jaffas.rest.R;
import org.eclipse.microprofile.config.Config;
import org.yaml.snakeyaml.Yaml;

import jakarta.inject.Inject;
import java.io.InputStream;
import java.util.*;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * This class is meant to be shared among all microservices.
 * <p>
 * It contains security logic
 */
public abstract class Security {

    //wildcard scope (needed for system admin)
    public static final String SCOPE_WILDCARD = "*:*";

    private static final Logger LOG = Logger.getLogger(Security.class.getName());
    @Inject
    protected Config config;

    public abstract String getApplicationName();

    public abstract List<ApplicationRole> getRoles();

    public String getClientId() {
        return config.getValue("auth.client.clientId", String.class);
    }

    /**
     * Security gets parsed from Openapi specification in yaml format.
     * <p>
     * All roles must be defined in:
     * components:
     * securitySchemes:
     * "shemeName":
     * flows:
     * "flowName":
     * scopes:
     * system: system permissions
     * accessAdmin: User access administrator
     * ....
     * <p>
     * Each operation defines scopes and permissions required to call.
     * <p>
     * security:
     * - "shemeName":
     * - 'userRole:cre'
     * - accessAdmin
     * - system
     * <p>
     * Above example shows accessAdmin and system as roles and userRole:cre as permission. Roles MUST be defined in securitySchemes. Parsed security item is defined as permission if not defined in flow scopes.
     * <p>
     * Each operation may implement further security requirements (like user check...).
     *
     * @param yamlStream
     */
    public SyncRolePermissions readYamlSecurity(InputStream yamlStream, boolean useXSecurity) {
        final Yaml yaml = new Yaml();
        final Map<String, Object> loaded = yaml.load(yamlStream);
        final Map<String, Object> obj = loaded == null ? Map.of() : loaded;

        final Map<String, Set<String>> scopeMap = new HashMap<>();
        final Map<String, String> scopeDescMap = new HashMap<>();
        final Map<String, String> permissionDescMap = new HashMap<>();

        this.getRoles().stream().forEach(appRole -> {
            //copy, so parsing does not mutate the caller's ApplicationRole
            scopeMap.put(appRole.getName(), new HashSet<>(appRole.getPermissions()));
            scopeDescMap.put(appRole.getName(), appRole.getDescription());
            appRole.getPermissions().stream().forEach(perm -> permissionDescMap.put(perm, null));
        });


        final Map<String, Map> components = (Map<String, Map>) obj.get("components");
        final Map<String, Map> securitySchemes = components == null ? null : (Map<String, Map>) components.get("securitySchemes");
        if (securitySchemes != null) {
            for (Map.Entry<String, Map> def : securitySchemes.entrySet()) {
                if (def.getValue() == null || !"oauth2".equalsIgnoreCase(String.valueOf(def.getValue().get("type")))) {
                    continue;
                }
                Map<String, Map> flows = (Map) def.getValue().get("flows");
                if (flows == null) {
                    continue;
                }
                for (Map.Entry<String, Map> flow : flows.entrySet()) {
                    if (flow == null || flow.getValue() == null) {
                        continue;
                    }
                    Map<String, String> scopeNameDesc = (Map<String, String>) flow.getValue().get("scopes");
                    if (scopeNameDesc == null) {
                        continue;
                    }
                    scopeNameDesc.forEach((scope, desc) -> {
                        //keep permissions of roles defined in code (or in another flow)
                        scopeMap.computeIfAbsent(scope, k -> new HashSet<>());
                        scopeDescMap.compute(scope, (k, existing) -> existing != null ? existing : desc);
                    });
                }
            }
        }

        final Map<String, Object> map = (Map<String, Object>) obj.get("paths");
        for (Map.Entry<String, Object> path : (map == null ? Map.<String, Object>of() : map).entrySet()) {
            if (!(path.getValue() instanceof Map)) {
                continue;
            }
            Map<String, Object> api = (Map<String, Object>) path.getValue();
            for (Map.Entry<String, Object> method : api.entrySet()) {
                //path items also hold non-operation keys such as "parameters" (a list), "summary", "$ref"...
                if (!(method.getValue() instanceof Map)) {
                    continue;
                }

                final Set<String> methodRoles = new HashSet<>();
                final Set<String> methodPermissions = new HashSet<>();

                final Map methodProps = (Map) method.getValue();
                final String operationId = (String) methodProps.get("operationId");
                final String description = (String) methodProps.get("description");

                final List<Map> securities = (List<Map>) methodProps.get("security");

                if (securities != null) {
                    for (Map<String, List<String>> auth : securities) {
                        if (auth == null) {
                            continue;
                        }
                        for (Map.Entry<String, List<String>> scope : auth.entrySet()) {
                            if (scope.getValue() == null) {
                                continue;
                            }
                            Set<String> permissions = new HashSet<>(scope.getValue());
                            Set<String> roles = new HashSet<>(scopeMap.keySet());
                            roles.retainAll(permissions);
                            methodRoles.addAll(roles);
                            permissions.removeAll(roles);//scope.getValue() - registered scopes = permissions

                            permissions.stream().forEach(permission -> {
                                String existingDesc = permissionDescMap.get(permission);
                                if (existingDesc == null) {
                                    existingDesc = operationId + ": " + description;
                                } else {
                                    existingDesc = existingDesc + " | " + operationId + ": " + description;
                                }
                                permissionDescMap.put(permission, existingDesc);
                            });
                            methodPermissions.addAll(permissions);
                        }
                    }
                }

                final List<Map<String, Object>> xSecurity = useXSecurity ? (List<Map<String, Object>>) methodProps.get("x-security") : null;
                if (xSecurity != null) {
                    //entries such as "- 'pet:write':" have a null value, so Collectors.toMap cannot be used
                    final Map<String, String> permissions = new LinkedHashMap<>();
                    for (Map<String, Object> item : xSecurity) {
                        if (item == null) {
                            continue;
                        }
                        item.forEach((name, value) -> {
                            if (name == null || scopeMap.containsKey(name)) {
                                return; //roles are not permissions
                            }
                            String desc = value == null ? null : value.toString();
                            permissions.put(name, R.isBlank(desc) ? description : desc);
                        });
                    }

                    permissionDescMap.putAll(permissions);
                    methodPermissions.addAll(permissions.keySet());
                }
                methodRoles.stream().forEach(role -> scopeMap.get(role).addAll(methodPermissions));
            }
        }

        final List<SyncRole> applicationRolePermissions = scopeMap.entrySet().stream()
                .filter(e -> !SCOPE_WILDCARD.equals(e.getKey()))
                .map(roleEntry -> {
                    SyncRole applicationRole = new SyncRole();
                    applicationRole.setName(roleEntry.getKey());
                    applicationRole.setDescription(scopeDescMap.get(roleEntry.getKey()));
                    roleEntry.getValue().stream().forEach(permission -> applicationRole.addPermissionsItem(permission));
                    return applicationRole;
                }).collect(Collectors.toList());

        final List<SyncPermission> applicationPermissions = permissionDescMap.entrySet().stream().map(e -> new SyncPermission().name(e.getKey()).description(e.getValue())).collect(Collectors.toList());

        final SyncRolePermissions result = new SyncRolePermissions();
        result.setPermissions(applicationPermissions);
        result.setRolePermissions(applicationRolePermissions);

        return result;
    }

    public static class ApplicationRole {
        private String name;
        private String description;
        private Set<String> permissions;

        public ApplicationRole(String name, String description) {
            this.name = name;
            this.description = description;
            this.permissions = new HashSet<>();
        }

        public ApplicationRole addPermission(String name) {
            permissions.add(name);
            return this;
        }

        public String getName() {
            return name;
        }

        public String getDescription() {
            return description;
        }

        public Set<String> getPermissions() {
            return permissions;
        }
    }

}
