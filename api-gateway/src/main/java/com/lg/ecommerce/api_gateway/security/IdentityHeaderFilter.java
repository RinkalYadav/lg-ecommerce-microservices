package com.lg.ecommerce.api_gateway.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class IdentityHeaderFilter extends OncePerRequestFilter {

    private static final Set<String> UNTRUSTED_HEADERS = Set.of(
            "x-user-id", "x-user-email", "x-user-role");

    private static boolean isUntrusted(String name) {
        return name != null
                && UNTRUSTED_HEADERS.contains(
                        name.toLowerCase(Locale.ROOT));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        // Applies even on public routes; does not touch Authorization.
        HttpServletRequest sanitized =
                new HttpServletRequestWrapper(request) {

                    @Override
                    public String getHeader(String name) {
                        return isUntrusted(name)
                                ? null : super.getHeader(name);
                    }

                    @Override
                    public Enumeration<String> getHeaders(String name) {
                        return isUntrusted(name)
                                ? Collections.emptyEnumeration()
                                : super.getHeaders(name);
                    }

                    @Override
                    public Enumeration<String> getHeaderNames() {
                        Enumeration<String> names = super.getHeaderNames();
                        if (names == null) {
                            return Collections.emptyEnumeration();
                        }
                        List<String> allowed = Collections.list(names)
                                .stream()
                                .filter(name -> !isUntrusted(name))
                                .toList();
                        return Collections.enumeration(allowed);
                    }

                    @Override
                    public int getIntHeader(String name) {
                        return isUntrusted(name)
                                ? -1 : super.getIntHeader(name);
                    }

                    @Override
                    public long getDateHeader(String name) {
                        return isUntrusted(name)
                                ? -1L : super.getDateHeader(name);
                    }
                };

        filterChain.doFilter(sanitized, response);
    }
}
