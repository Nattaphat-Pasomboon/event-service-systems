package com.event.backend.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    @RestController
    static class Failing {
        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException("jdbc password=secret");
        }

        @GetMapping("/duplicate")
        void duplicate() {
            throw new DataIntegrityViolationException("uk_name");
        }

        @GetMapping("/needs")
        void needs(@RequestParam String name) {
        }
    }

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new Failing())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void anUnexpectedErrorAnswers500WithAReferenceAndWithoutInternalDetail() throws Exception {
        mockMvc.perform(get("/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(containsString("รหัสอ้างอิง")))
                .andExpect(jsonPath("$.message").value(not(containsString("secret"))));
    }

    @Test
    void anUncaughtConstraintViolationAnswers409() throws Exception {
        mockMvc.perform(get("/duplicate")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void frameworkErrorsKeepTheirStatusAndUseTheSameBody() throws Exception {
        mockMvc.perform(get("/needs")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
        mockMvc.perform(post("/needs")).andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.success").value(false));
    }
}
