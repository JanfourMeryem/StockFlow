
package com.stockflow.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;

public record Actor(Long id, String name, String email, String password, Long departmentId,
                    boolean active, Instant credentialsChangedAt, Set<String> permissions) implements UserDetails {
    public boolean can(String permission) {
        return permissions.contains(permission);
    }

    public void require(String permission) {
        if (!can(permission)) {
            throw new AccessDeniedException("Permission requise.");
        }
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return permissions.stream().map(SimpleGrantedAuthority::new).toList();
    }

    @Override public String getUsername() { return email; }
    @Override public String getPassword() { return password; }
    @Override public boolean isEnabled() { return active; }

    public Actor sessionIdentity() {
        return new Actor(id, name, email, null, departmentId, active, credentialsChangedAt, permissions);
    }
}
