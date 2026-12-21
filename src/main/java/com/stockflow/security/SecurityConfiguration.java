
package com.stockflow.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Objects;

@Configuration
public class SecurityConfiguration {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    DaoAuthenticationProvider authenticationProvider(AccountDetails details, PasswordEncoder encoder) {
        var provider = new DaoAuthenticationProvider(details) {
            @Override
            protected Authentication createSuccessAuthentication(Object principal, Authentication authentication,
                                                                 UserDetails user) {
                var verified = super.createSuccessAuthentication(principal, authentication, user);
                var actor = ((Actor) user).sessionIdentity();
                var result = UsernamePasswordAuthenticationToken.authenticated(actor, null, verified.getAuthorities());
                result.setDetails(verified.getDetails());
                return result;
            }
        };
        provider.setPasswordEncoder(encoder);
        return provider;
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, AccountDetails details) throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        http.authorizeHttpRequests(rules -> rules
                        .requestMatchers("/login", "/assets/**", "/fonts/**", "/favicon.ico", "/actuator/health", "/error").permitAll()
                        .anyRequest().authenticated())
                .formLogin(login -> login.loginPage("/login").usernameParameter("email").defaultSuccessUrl("/", true))
                .httpBasic(basic -> {})
                .exceptionHandling(errors -> errors
                        .defaultAuthenticationEntryPointFor(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                                paths.matcher("/api/**"))
                        .defaultAuthenticationEntryPointFor(new LoginUrlAuthenticationEntryPoint("/login"),
                                paths.matcher("/**")))
                .logout(logout -> logout.logoutSuccessUrl("/login?logout"))
                .csrf(csrf -> csrf.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .addFilterBefore(new CurrentAccountFilter(details), AuthorizationFilter.class);
        return http.build();
    }

    private static class CurrentAccountFilter extends OncePerRequestFilter {
        private final AccountDetails details;

        CurrentAccountFilter(AccountDetails details) {
            this.details = details;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws IOException, ServletException {
            var context = SecurityContextHolder.getContext();
            var authentication = context.getAuthentication();
            if (authentication != null && authentication.getPrincipal() instanceof Actor actor) {
                var refreshed = details.activeActor(actor.id()).orElse(null);
                if (refreshed == null || !Objects.equals(refreshed.credentialsChangedAt(), actor.credentialsChangedAt())) {
                    new SecurityContextLogoutHandler().logout(request, response, authentication);
                } else {
                    context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                            refreshed, null, refreshed.getAuthorities()));
                    // Make the cookie available to the same-origin Swagger client.
                    if (request.getAttribute(CsrfToken.class.getName()) instanceof CsrfToken token) {
                        token.getToken();
                    }
                }
            }
            chain.doFilter(request, response);
        }
    }
}
