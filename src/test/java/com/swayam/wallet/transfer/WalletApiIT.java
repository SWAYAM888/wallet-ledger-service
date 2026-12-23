package com.swayam.wallet.transfer;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.swayam.wallet.AbstractIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "app.rate-limit.transfers-per-minute=100000")
@AutoConfigureMockMvc
class WalletApiIT extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void fullTransferFlowWithIdempotentReplayAndLedger() throws Exception {
        String alice = createAccount("Alice API");
        String bob = createAccount("Bob API");
        deposit(alice, 5_000);
        String key = "api-flow-" + UUID.randomUUID();
        String body = transferJson(alice, bob, 1_200);

        mockMvc.perform(post("/api/v1/transfers").header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fromBalanceAfter").value(3_800))
                .andExpect(jsonPath("$.toBalanceAfter").value(1_200));

        mockMvc.perform(post("/api/v1/transfers").header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.fromBalanceAfter").value(3_800));

        mockMvc.perform(get("/api/v1/accounts/" + alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(3_800));

        mockMvc.perform(get("/api/v1/accounts/" + alice + "/ledger"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].direction").value("DEBIT"));

        mockMvc.perform(get("/api/v1/accounts/" + alice + "/ledger").param("direction", "CREDIT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)));
    }

    @Test
    void insufficientFundsReturns422AndChangesNothing() throws Exception {
        String alice = createAccount("Poor Alice");
        String bob = createAccount("Rich Bob");
        deposit(alice, 100);

        mockMvc.perform(post("/api/v1/transfers").header("Idempotency-Key", "poor-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON).content(transferJson(alice, bob, 101)))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(get("/api/v1/accounts/" + alice))
                .andExpect(jsonPath("$.balance").value(100));
        mockMvc.perform(get("/api/v1/accounts/" + bob))
                .andExpect(jsonPath("$.balance").value(0));
    }

    @Test
    void invalidRequestsReturn4xx() throws Exception {
        String alice = createAccount("Validation Alice");

        mockMvc.perform(post("/api/v1/transfers").header("Idempotency-Key", "same-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON).content(transferJson(alice, alice, 10)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/transfers").header("Idempotency-Key", "zero-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON).content(transferJson(alice, UUID.randomUUID().toString(), 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount").exists());

        mockMvc.perform(post("/api/v1/transfers")
                        .contentType(MediaType.APPLICATION_JSON).content(transferJson(alice, UUID.randomUUID().toString(), 10)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/transfers").header("Idempotency-Key", "ghost-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON).content(transferJson(alice, UUID.randomUUID().toString(), 10)))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerName\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.ownerName").exists());

        mockMvc.perform(get("/api/v1/accounts/not-a-uuid")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/accounts/" + UUID.randomUUID())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/accounts").param("sort", "doesNotExist,asc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void accountsCanBeFilteredSortedAndPaginated() throws Exception {
        String marker = "Filter" + UUID.randomUUID().toString().substring(0, 8);
        createAccount(marker + " One");
        createAccount(marker + " Two");
        createAccount(marker + " Three");

        mockMvc.perform(get("/api/v1/accounts").param("owner", marker.toLowerCase())
                        .param("size", "2").param("sort", "ownerName,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].ownerName").value(marker + " One"));
    }

    @Test
    void healthAndOpenApiEndpointsAreExposed() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/transfers']").exists());
    }

    private String createAccount(String owner) throws Exception {
        String response = mockMvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerName\":\"" + owner + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }

    private void deposit(String accountId, long amount) throws Exception {
        mockMvc.perform(post("/api/v1/accounts/" + accountId + "/deposit")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":" + amount + "}"))
                .andExpect(status().isOk());
    }

    private static String transferJson(String from, String to, long amount) {
        return "{\"fromAccountId\":\"" + from + "\",\"toAccountId\":\"" + to + "\",\"amount\":" + amount + "}";
    }
}
