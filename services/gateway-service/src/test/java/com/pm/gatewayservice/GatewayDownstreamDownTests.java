package com.pm.gatewayservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Port 1 refuses connections, standing in for a service that is down.
@SpringBootTest(properties = {
        "EVENT_SERVICE_URL=http://localhost:1",
        "gateway.jwt.secret=test-gateway-secret-minimum-32-characters",
        "gateway.jwt.issuer=test-issuer"
})
@AutoConfigureMockMvc
class GatewayDownstreamDownTests {
    @Autowired
    private MockMvc mockMvc;

    @Test
    void unreachableServiceGivesBadGatewayProblem() throws Exception {
        mockMvc.perform(get("/api/events"))
                .andExpect(status().isBadGateway())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Downstream service unavailable"));
    }
}
