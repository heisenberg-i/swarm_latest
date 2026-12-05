// PURPOSE: Authentication and authorization component for SWARM API security.

package com.biopower.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import org.springframework.security.core.context.SecurityContextHolder;

import org.springframework.security.core.userdetails.UserDetails;

import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;

import org.springframework.stereotype.Component;

import org.springframework.util.StringUtils;

import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter
        extends OncePerRequestFilter {

    private final JwtTokenProvider tokenProvider;

    private final CustomUserDetailsService userDetailsService;

    @Override
    protected boolean shouldNotFilter(
            HttpServletRequest request
    ) {

        String path = request.getServletPath();

        return path != null
                && path.startsWith("/partner/v1");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        try {

            String jwt = getJwtFromRequest(request);

            if (StringUtils.hasText(jwt)

                    && tokenProvider.validateToken(jwt)) {

                Long userId =
                        tokenProvider.getUserIdFromToken(jwt);

                UserDetails userDetails =
                        userDetailsService.loadUserById(userId);

                // Disabled, locked or expired accounts must not
                // receive an authenticated security context.

                if (userDetails.isEnabled()

                        && userDetails.isAccountNonExpired()

                        && userDetails.isAccountNonLocked()

                        && userDetails.isCredentialsNonExpired()) {

                    UsernamePasswordAuthenticationToken authentication =

                            new UsernamePasswordAuthenticationToken(

                                    userDetails,

                                    null,

                                    userDetails.getAuthorities()
                            );

                    authentication.setDetails(

                            new WebAuthenticationDetailsSource()

                                    .buildDetails(request)
                    );

                    SecurityContextHolder.getContext()

                            .setAuthentication(authentication);

                } else {

                    SecurityContextHolder.clearContext();
                }
            }

        } catch (Exception ignored) {

            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(
                request,
                response
        );
    }

    private String getJwtFromRequest(
            HttpServletRequest request
    ) {

        String bearer =
                request.getHeader("Authorization");

        if (StringUtils.hasText(bearer)

                && bearer.startsWith("Bearer ")) {

            return bearer.substring(7);
        }

        return null;
    }
}
