package com.nexabank.security;

import com.nexabank.auth.*;
import org.springframework.security.core.userdetails.*;
import org.springframework.stereotype.Service;
import java.util.UUID;

@Service
public class CustomUserDetailsService implements UserDetailsService {
    private final UserRepository users;
    private final RoleRepository roles;
    private final RefreshTokenRepository sessions;

    CustomUserDetailsService(UserRepository users, RoleRepository roles, RefreshTokenRepository sessions) {
        this.users = users;
        this.roles = roles;
        this.sessions = sessions;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        return details(users.find(email, false).orElseThrow(() -> new UsernameNotFoundException("Unknown")));
    }

    public UserDetails session(UUID id, UUID family) {
        if (!sessions.active(id, family)) throw new UsernameNotFoundException("Inactive");
        var user = users.byId(id);
        return loadUserByUsername(user);
    }

    private UserDetails details(UserRepository.Account account) {
        return User.withUsername(account.email()).password(account.hash())
            .authorities(roles.authorities(account.id()).toArray(String[]::new))
            .disabled(!account.active() || !account.verified()).accountLocked(account.locked()).build();
    }
}
