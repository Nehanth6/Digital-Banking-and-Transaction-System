package com.nexabank.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
public class GlobalExceptionHandler implements AuthenticationEntryPoint, AccessDeniedHandler {
    private final ObjectMapper mapper;
    public GlobalExceptionHandler(ObjectMapper mapper) { this.mapper = mapper; }

    public static ProblemDetail problem(HttpStatus status, String code, String message) {
        var problem = ProblemDetail.forStatusAndDetail(status, message);
        problem.setProperty("code", code);
        problem.setProperty("timestamp", Instant.now());
        problem.setProperty("correlationId", UUID.randomUUID());
        return problem;
    }

    public void write(HttpServletResponse response, ProblemDetail error) throws IOException {
        response.setStatus(error.getStatus());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), error);
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException exception) throws IOException {
        write(response, unauthorized());
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException exception) throws IOException {
        write(response, denied());
    }

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail unauthorized() {
        return problem(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
            "Sign-in failed or the session expired. Check your credentials and email verification.");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail denied() {
        return problem(HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied or request verification failed.");
    }

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentNotValidException.class,
        HttpMessageNotReadableException.class, org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    public ProblemDetail invalid() {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Check the supplied fields or request a new link.");
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail unexpected() {
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Request could not be completed.");
    }
}
