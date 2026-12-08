package org.example.tenatdesk.common.error;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import org.example.tenatdesk.common.web.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests the handler on its own: a standalone MockMvc with just the controller, the advice and the
 * request-id filter. No Spring context and no security chain (security errors are covered by the API tests).
 */
class GlobalExceptionHandlerTest {

    MockMvc mvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .addFilters(new RequestIdFilter())
            .build();

    @Test
    void apiExceptionBecomesProblemWithCodeAndRequestId() throws Exception {
        mvc.perform(get("/test/tickets/42").header(RequestIdFilter.HEADER, "req-123"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(RequestIdFilter.HEADER, "req-123"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Ticket '42' was not found"))
                .andExpect(jsonPath("$.requestId").value("req-123"))
                .andExpect(jsonPath("$.timestamp").value(notNullValue()))
                .andExpect(jsonPath("$.instance").value("/test/tickets/42"));
    }

    @Test
    void invalidBodyListsFieldErrors() throws Exception {
        mvc.perform(post("/test/tickets").contentType(MediaType.APPLICATION_JSON).content("{\"subject\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("subject"))
                .andExpect(jsonPath("$.errors[0].message").value(notNullValue()));
    }

    @Test
    void invalidRequestParamListsParameterErrors() throws Exception {
        mvc.perform(get("/test/tickets").param("size", "500"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("size"));
    }

    @Test
    void malformedJsonIsBadRequest() throws Exception {
        mvc.perform(post("/test/tickets").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void dataIntegrityViolationIsConflictWithoutSqlDetails() throws Exception {
        mvc.perform(get("/test/duplicate"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.detail").value(not(containsString("uk_secret_constraint"))));
    }

    @Test
    void unexpectedExceptionHidesInternalMessage() throws Exception {
        mvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred"));
    }

    @Test
    void frameworkErrorsGetACodeToo() throws Exception {
        mvc.perform(post("/test/boom"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
                .andExpect(jsonPath("$.requestId").value(notNullValue()));
    }

    @Test
    void accessDeniedFromMethodSecurityIsForbiddenNotServerError() throws Exception {
        mvc.perform(get("/test/denied"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void unknownRouteIsNotFound() throws Exception {
        mvc.perform(get("/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    record CreateTicket(@NotBlank String subject) {
    }

    @RestController
    static class ThrowingController {

        @GetMapping("/test/tickets/{id}")
        String find(@PathVariable String id) {
            throw new ResourceNotFoundException("Ticket", id);
        }

        @GetMapping("/test/tickets")
        String list(@RequestParam @Max(100) int size) {
            return "ok";
        }

        @PostMapping("/test/tickets")
        String create(@Valid @RequestBody CreateTicket body) {
            return "ok";
        }

        @GetMapping("/test/duplicate")
        String duplicate() {
            throw new DataIntegrityViolationException("duplicate key violates uk_secret_constraint");
        }

        @GetMapping("/test/denied")
        String denied() {
            throw new AccessDeniedException("no");
        }

        @GetMapping("/test/boom")
        String boom() {
            throw new IllegalStateException("db password is hunter2");
        }
    }
}
