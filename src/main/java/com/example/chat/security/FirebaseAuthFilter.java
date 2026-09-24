package com.example.chat.security;

import java.io.IOException;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.example.chat.constants.ErrorCodeConstants;
import com.example.chat.constants.ErrorMessageConstants;
import com.example.chat.constants.FirebaseConstants;
import com.example.chat.constants.HttpConstants;
import com.example.chat.constants.ResponseFieldConstants;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseToken;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class FirebaseAuthFilter extends OncePerRequestFilter {

    private final ObjectMapper mapper = new ObjectMapper();
    private final FirebaseApp firebaseApp;

    public FirebaseAuthFilter(FirebaseApp firebaseApp) {
        this.firebaseApp = firebaseApp;
    }

    private Map<String, String> err(String code, String text) {
        return Map.of(ResponseFieldConstants.ERROR_CODE, code, ResponseFieldConstants.ERROR_TEXT, text);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String path = request.getRequestURI();
        // allow unauthenticated admin auth endpoints
        if (path.startsWith("/api/admin/auth")) {
            filterChain.doFilter(request, response);
            return;
        }

        String auth = request.getHeader(HttpConstants.AUTHORIZATION_HEADER);
        if (auth == null || !auth.startsWith(HttpConstants.BEARER_PREFIX)) {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType(HttpConstants.JSON_CONTENT_TYPE);
            response.getWriter().write(mapper.writeValueAsString(err(
                    ErrorCodeConstants.NO_TOKEN,
                    ErrorMessageConstants.MISSING_BEARER_TOKEN
            )));
            return;
        }

        String idToken = auth.substring(HttpConstants.BEARER_PREFIX.length());
        try {
            FirebaseToken decoded = FirebaseAuth.getInstance(firebaseApp).verifyIdToken(idToken, true);
            // Optionally set attribute for downstream controllers
            request.setAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE, decoded.getUid());
            filterChain.doFilter(request, response);
        } catch (FirebaseAuthException fae) {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType(HttpConstants.JSON_CONTENT_TYPE);
            String code = ErrorCodeConstants.INVALID_TOKEN;
            String text = ErrorMessageConstants.INVALID_OR_EXPIRED_TOKEN;
            if (fae.getAuthErrorCode() != null) {
                text = fae.getMessage();
            }
            try {
                response.getWriter().write(mapper.writeValueAsString(err(code, text)));
            } catch (IOException io) {
                throw new ServletException(io);
            }
        }
    }
}
