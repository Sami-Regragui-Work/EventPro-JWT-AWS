package com.eventpro.security;

import com.eventpro.entity.users.Client;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(ServiceAccessDeniedIT.DeniedController.class)
class ServiceAccessDeniedIT extends AbstractSecurityIT {

    @Test
    void anAccessDeniedFromInsideTheApplicationBecomesA403() throws Exception {
        Client client = this.aClient();

        this.mockMvc.perform(get("/api/v1/auth/denied").with(this.as(client)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    @RestController
    static class DeniedController {
        @GetMapping("/api/v1/auth/denied")
        void denied() {
            throw new AccessDeniedException("You do not have permission to perform this action");
        }
    }
}
