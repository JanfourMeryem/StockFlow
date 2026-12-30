
package com.stockflow.security;

import com.stockflow.persistence.Model.Account;
import com.stockflow.persistence.Repositories.Accounts;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class AccountDetails implements UserDetailsService {
    private final Accounts accounts;

    public AccountDetails(Accounts accounts) {
        this.accounts = accounts;
    }

    @Override
    public Actor loadUserByUsername(String email) {
        return accounts.findByEmail(email.strip().toLowerCase(Locale.ROOT))
                .filter(account -> account.deletedAt == null).map(AccountDetails::actor)
                .orElseThrow(() -> new UsernameNotFoundException("Compte introuvable."));
    }

    public Optional<Actor> activeActor(Long id) {
        return accounts.findById(id).filter(account -> account.active && account.deletedAt == null)
                .map(AccountDetails::actor).map(Actor::sessionIdentity);
    }

    private static Actor actor(Account account) {
        var permissions = account.roles.stream().flatMap(role -> role.permissions.stream())
                .collect(Collectors.toUnmodifiableSet());
        return new Actor(account.id, account.name, account.email, account.passwordHash, account.departmentId,
                account.active, account.credentialsChangedAt, permissions);
    }
}
