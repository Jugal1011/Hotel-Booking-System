package com.hotelBookingSystem.advice;

import com.hotelBookingSystem.exception.ResourceNotFoundException;
import io.jsonwebtoken.JwtException;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class GlobalExceptionHandlerAndResponseTest {

    private final GlobalExceptionHandler exceptionHandler = new GlobalExceptionHandler();
    private final GlobalResponseHandler responseHandler = new GlobalResponseHandler();

    @Test
    void handleResourceNotFound_returns404ApiResponse() {
        ResponseEntity<ApiResponse<?>> res = exceptionHandler.handleResourceNotFound(new ResourceNotFoundException("Not found"));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(res.getBody().getError().getMessage()).isEqualTo("Not found");
    }

    @Test
    void handleAuthenticationAndJwtExceptions_return401ApiResponse() {
        ResponseEntity<ApiResponse<?>> authRes = exceptionHandler.handleAuthenticationException(new BadCredentialsException("Bad creds"));
        ResponseEntity<ApiResponse<?>> jwtRes = exceptionHandler.handleJwtException(new JwtException("Expired"));

        assertThat(authRes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(jwtRes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void handleAccessDenied_returns403ApiResponse() {
        ResponseEntity<ApiResponse<?>> res = exceptionHandler.handleAccessDeniedException(new AccessDeniedException("Denied"));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(res.getBody().getError().getMessage()).isEqualTo("Denied");
    }

    @Test
    void handleUnreadableAndConstraintViolation_return400ApiResponse() {
        ResponseEntity<ApiResponse<?>> unreadable = exceptionHandler.handleUnreadableRequest(
                new HttpMessageNotReadableException("bad json", mock(HttpInputMessage.class)));
        ResponseEntity<ApiResponse<?>> constraint = exceptionHandler.handleConstraintViolation(
                new ConstraintViolationException("invalid", Set.of()));

        assertThat(unreadable.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(constraint.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void handleGenericException_returns500ApiResponse() {
        ResponseEntity<ApiResponse<?>> res = exceptionHandler.handleInternalServerError(new RuntimeException("Boom"));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(res.getBody().getError().getMessage()).isEqualTo("Boom");
    }

    @Test
    void globalResponseHandler_wrapsNormalBodyAndSkipsApiResponseAndDocs() {
        MockHttpServletRequest normalReq = new MockHttpServletRequest("GET", "/api/v1/users/profile");
        MockHttpServletRequest docsReq = new MockHttpServletRequest("GET", "/api/v1/v1/api-docs");
        MockHttpServletResponse servletRes = new MockHttpServletResponse();

        Object wrapped = responseHandler.beforeBodyWrite("hello", mock(MethodParameter.class), MediaType.APPLICATION_JSON,
                null, new ServletServerHttpRequest(normalReq), new ServletServerHttpResponse(servletRes));
        assertThat(wrapped).isInstanceOf(ApiResponse.class);
        assertThat(((ApiResponse<?>) wrapped).getData()).isEqualTo("hello");

        ApiResponse<String> alreadyWrapped = new ApiResponse<>("ok");
        Object same = responseHandler.beforeBodyWrite(alreadyWrapped, mock(MethodParameter.class), MediaType.APPLICATION_JSON,
                null, new ServletServerHttpRequest(normalReq), new ServletServerHttpResponse(servletRes));
        assertThat(same).isSameAs(alreadyWrapped);

        Object docsBody = responseHandler.beforeBodyWrite("openapi", mock(MethodParameter.class), MediaType.APPLICATION_JSON,
                null, new ServletServerHttpRequest(docsReq), new ServletServerHttpResponse(servletRes));
        assertThat(docsBody).isEqualTo("openapi");
    }
}
