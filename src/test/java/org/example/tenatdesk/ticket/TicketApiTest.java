package org.example.tenatdesk.ticket;

import com.jayway.jsonpath.JsonPath;
import org.example.tenatdesk.ApiTestSupport.SignedUpTenant;
import org.example.tenatdesk.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.example.tenatdesk.ApiTestSupport.PASSWORD;
import static org.example.tenatdesk.ApiTestSupport.as;
import static org.example.tenatdesk.ApiTestSupport.createUser;
import static org.example.tenatdesk.ApiTestSupport.login;
import static org.example.tenatdesk.ApiTestSupport.signup;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end ticket tests. Each test signs up a fresh company with an admin, an agent and two customers.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class TicketApiTest {

    @Autowired
    MockMvc mvc;

    SignedUpTenant company;
    String admin;
    String agent;
    UUID agentId;
    String alice;      // customer
    UUID aliceId;
    String bob;        // customer
    UUID customerBobId;

    @BeforeEach
    void setUp() throws Exception {
        company = signup(mvc);
        admin = company.adminToken();
        agentId = createUser(mvc, admin, "agent@example.com", "AGENT");
        aliceId = createUser(mvc, admin, "alice@example.com", "CUSTOMER");
        customerBobId = createUser(mvc, admin, "bob@example.com", "CUSTOMER");
        agent = login(mvc, company.slug(), "agent@example.com", PASSWORD);
        alice = login(mvc, company.slug(), "alice@example.com", PASSWORD);
        bob = login(mvc, company.slug(), "bob@example.com", PASSWORD);
    }

    @Nested
    class Creating {

        @Test
        void customerOpensTicketForThemselvesWithSequentialNumbers() throws Exception {
            createTicket(alice, "Printer on fire")
                    .andExpect(status().isCreated())
                    .andExpect(header().string("Location", "/api/tickets/1"))
                    .andExpect(jsonPath("$.number").value(1))
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.priority").value("NORMAL"))
                    .andExpect(jsonPath("$.requester.id").value(aliceId.toString()))
                    .andExpect(jsonPath("$.assignee").doesNotExist());
            createTicket(bob, "Second").andExpect(jsonPath("$.number").value(2));
        }

        @Test
        void numbersArePerCompany() throws Exception {
            createTicket(alice, "In company one");
            SignedUpTenant other = signup(mvc);

            createTicket(other.adminToken(), "First ticket of company two")
                    .andExpect(jsonPath("$.number").value(1));
        }

        @Test
        void staffCanOpenTicketOnBehalfOfCustomerButCustomerCannotForOthers() throws Exception {
            mvc.perform(as(agent, post("/api/tickets")).contentType(MediaType.APPLICATION_JSON).content("""
                            {"subject": "Phoned in", "description": "Customer called", "requesterId": "%s"}"""
                            .formatted(aliceId)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.requester.id").value(aliceId.toString()));

            mvc.perform(as(bob, post("/api/tickets")).contentType(MediaType.APPLICATION_JSON).content("""
                            {"subject": "Impersonation", "description": "x", "requesterId": "%s"}"""
                            .formatted(aliceId)))
                    .andExpect(status().isForbidden());
        }

        @Test
        void invalidTicketIsRejected() throws Exception {
            mvc.perform(as(alice, post("/api/tickets")).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"subject\": \"\", \"description\": \"x\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("subject"));
        }
    }

    @Nested
    class Visibility {

        @Test
        void customersSeeOnlyTheirOwnTicketsStaffSeeAll() throws Exception {
            createTicket(alice, "Alice's");
            createTicket(bob, "Bob's");

            mvc.perform(as(alice, get("/api/tickets")))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].subject").value("Alice's"));
            mvc.perform(as(alice, get("/api/tickets/2")))
                    .andExpect(status().isNotFound());
            mvc.perform(as(agent, get("/api/tickets")))
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        void anotherCompanysTicketsAreInvisible() throws Exception {
            createTicket(alice, "Secret of company one");
            SignedUpTenant other = signup(mvc);

            mvc.perform(as(other.adminToken(), get("/api/tickets/1")))
                    .andExpect(status().isNotFound());
            mvc.perform(as(other.adminToken(), get("/api/tickets")))
                    .andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        void disabledUsersTokenStopsWorkingImmediately() throws Exception {
            mvc.perform(as(admin, patch("/api/users/" + aliceId)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"enabled\": false}")).andExpect(status().isOk());

            mvc.perform(as(alice, get("/api/tickets")))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    class Updating {

        @Test
        void staffUpdatesFieldsCustomersCannot() throws Exception {
            createTicket(alice, "Slow laptop");

            mvc.perform(as(agent, patch("/api/tickets/1")).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\": \"PENDING\", \"priority\": \"HIGH\", \"subject\": \"Very slow laptop\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.priority").value("HIGH"))
                    .andExpect(jsonPath("$.subject").value("Very slow laptop"))
                    .andExpect(jsonPath("$.version").value(1));

            mvc.perform(as(alice, patch("/api/tickets/1")).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"priority\": \"URGENT\"}"))
                    .andExpect(status().isForbidden());
        }

        @Test
        void resolvingSetsResolvedAtAndClosedIsFinal() throws Exception {
            createTicket(alice, "Done soon");

            setStatus("RESOLVED").andExpect(jsonPath("$.resolvedAt").value(notNullValue()));
            setStatus("CLOSED").andExpect(status().isOk());

            setStatus("OPEN")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CONFLICT"));
            comment(alice, "Hello?", false).andExpect(status().isConflict());
        }

        @Test
        void staleVersionIsRejected() throws Exception {
            createTicket(alice, "Concurrent edit");
            mvc.perform(as(agent, patch("/api/tickets/1")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"priority\": \"HIGH\", \"version\": 0}")).andExpect(status().isOk());

            // someone still holding version 0 tries to save
            mvc.perform(as(admin, patch("/api/tickets/1")).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"priority\": \"LOW\", \"version\": 0}"))
                    .andExpect(status().isConflict());
        }

        @Test
        void onlyAdminCanDelete() throws Exception {
            createTicket(alice, "Spam");
            comment(alice, "more spam", false);

            mvc.perform(as(agent, delete("/api/tickets/1"))).andExpect(status().isForbidden());
            mvc.perform(as(admin, delete("/api/tickets/1"))).andExpect(status().isNoContent());
            mvc.perform(as(admin, get("/api/tickets/1"))).andExpect(status().isNotFound());
        }
    }

    @Nested
    class Assignment {

        @Test
        void assignToAgentAndUnassign() throws Exception {
            createTicket(alice, "Needs an owner");

            assign(agentId).andExpect(status().isOk()).andExpect(jsonPath("$.assignee.id").value(agentId.toString()));
            mvc.perform(as(agent, get("/api/tickets").param("assignee", "me")))
                    .andExpect(jsonPath("$.totalElements").value(1));

            mvc.perform(as(admin, put("/api/tickets/1/assignee")).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"assigneeId\": null}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.assignee").doesNotExist());
        }

        @Test
        void cannotAssignToCustomerOrToAnotherCompanysAgent() throws Exception {
            createTicket(alice, "Needs an owner");
            SignedUpTenant other = signup(mvc);
            UUID foreignAgent = createUser(mvc, other.adminToken(), "their-agent@example.com", "AGENT");

            assign(customerBobId).andExpect(status().isBadRequest());
            assign(foreignAgent).andExpect(status().isBadRequest());
        }

        private ResultActions assign(UUID userId) throws Exception {
            return mvc.perform(as(admin, put("/api/tickets/1/assignee")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"assigneeId\": \"%s\"}".formatted(userId)));
        }
    }

    @Nested
    class Listing {

        @BeforeEach
        void tickets() throws Exception {
            createTicket(alice, "Email not syncing");          // #1
            createTicket(alice, "VPN 100% broken");            // #2
            createTicket(bob, "Email bounced");                // #3
            mvc.perform(as(agent, patch("/api/tickets/2")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"priority\": \"URGENT\", \"status\": \"PENDING\"}"));
            mvc.perform(as(agent, put("/api/tickets/3/assignee")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"assigneeId\": \"%s\"}".formatted(agentId)));
        }

        @Test
        void filtersCombine() throws Exception {
            mvc.perform(as(agent, get("/api/tickets").param("status", "OPEN")))
                    .andExpect(jsonPath("$.content[*].number", containsInAnyOrder(1, 3)));
            mvc.perform(as(agent, get("/api/tickets").param("priority", "URGENT", "HIGH")))
                    .andExpect(jsonPath("$.content[*].number", containsInAnyOrder(2)));
            mvc.perform(as(agent, get("/api/tickets").param("assignee", "none")))
                    .andExpect(jsonPath("$.content[*].number", containsInAnyOrder(1, 2)));
            mvc.perform(as(agent, get("/api/tickets").param("q", "EMAIL").param("status", "OPEN")))
                    .andExpect(jsonPath("$.content[*].number", containsInAnyOrder(1, 3)));
            mvc.perform(as(agent, get("/api/tickets").param("requesterId", customerBobId.toString())))
                    .andExpect(jsonPath("$.content[*].number", containsInAnyOrder(3)));
        }

        @Test
        void searchTreatsWildcardsLiterally() throws Exception {
            mvc.perform(as(agent, get("/api/tickets").param("q", "100%")))
                    .andExpect(jsonPath("$.content[*].number", containsInAnyOrder(2)));
            mvc.perform(as(agent, get("/api/tickets").param("q", "%")))
                    .andExpect(jsonPath("$.content[*].number", containsInAnyOrder(2)));
        }

        @Test
        void paginationAndSorting() throws Exception {
            mvc.perform(as(agent, get("/api/tickets").param("size", "2").param("sort", "number,asc")))
                    .andExpect(jsonPath("$.content[*].number", is(java.util.List.of(1, 2))))
                    .andExpect(jsonPath("$.totalElements").value(3))
                    .andExpect(jsonPath("$.totalPages").value(2));
            mvc.perform(as(agent, get("/api/tickets").param("sort", "description")))
                    .andExpect(status().isBadRequest());
            mvc.perform(as(agent, get("/api/tickets").param("assignee", "someone")))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void customerFiltersStayWithinTheirOwnTickets() throws Exception {
            mvc.perform(as(alice, get("/api/tickets").param("q", "Email")))
                    .andExpect(jsonPath("$.content[*].number", containsInAnyOrder(1)));
        }
    }

    @Nested
    class Comments {

        @Test
        void internalNotesAreHiddenFromCustomers() throws Exception {
            createTicket(alice, "Question");
            comment(alice, "Any update?", false).andExpect(status().isCreated());
            comment(agent, "Customer is a VIP", true).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.internal").value(true));
            comment(agent, "Working on it", false);

            mvc.perform(as(alice, get("/api/tickets/1/comments")))
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[*].internal", everyItem(is(false))));
            mvc.perform(as(agent, get("/api/tickets/1/comments")))
                    .andExpect(jsonPath("$.length()").value(3))
                    .andExpect(jsonPath("$[1].body").value("Customer is a VIP"))
                    .andExpect(jsonPath("$[1].author.id").value(agentId.toString()));
        }

        @Test
        void customerCannotWriteInternalNotesOrCommentOnOthersTickets() throws Exception {
            createTicket(alice, "Mine");
            comment(alice, "sneaky", true).andExpect(status().isForbidden());
            comment(bob, "hi", false).andExpect(status().isNotFound());
        }

        @Test
        void customerReplyReopensResolvedTicket() throws Exception {
            createTicket(alice, "Fixed?");
            setStatus("RESOLVED");

            comment(alice, "No, still broken", false).andExpect(status().isCreated());

            mvc.perform(as(alice, get("/api/tickets/1")))
                    .andExpect(jsonPath("$.status").value("OPEN"))
                    .andExpect(jsonPath("$.resolvedAt").doesNotExist());
        }
    }

    @Nested
    class Audit {

        @Test
        void historyRecordsWhoChangedWhat() throws Exception {
            createTicket(alice, "Track me");
            mvc.perform(as(agent, patch("/api/tickets/1")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\": \"PENDING\", \"priority\": \"HIGH\"}"));
            mvc.perform(as(admin, put("/api/tickets/1/assignee")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"assigneeId\": \"%s\"}".formatted(agentId)));
            comment(agent, "note", true);

            mvc.perform(as(agent, get("/api/tickets/1/history")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].action").value("TICKET_CREATED"))
                    .andExpect(jsonPath("$[0].actorId").value(aliceId.toString()))
                    .andExpect(jsonPath("$[?(@.field == 'status')].oldValue", hasItem("OPEN")))
                    .andExpect(jsonPath("$[?(@.field == 'status')].newValue", hasItem("PENDING")))
                    .andExpect(jsonPath("$[?(@.field == 'status')].actorId", hasItem(agentId.toString())))
                    .andExpect(jsonPath("$[?(@.field == 'priority')].newValue", hasItem("HIGH")))
                    .andExpect(jsonPath("$[?(@.action == 'TICKET_ASSIGNED')].newValue", hasItem(agentId.toString())))
                    .andExpect(jsonPath("$[?(@.action == 'COMMENT_ADDED')].field", hasItem("internalNote")));

            mvc.perform(as(alice, get("/api/tickets/1/history"))).andExpect(status().isForbidden());
        }

        @Test
        void deletedTicketKeepsItsHistory() throws Exception {
            String body = createTicket(alice, "Short-lived").andReturn().getResponse().getContentAsString();
            String ticketId = JsonPath.read(body, "$.id");
            mvc.perform(as(admin, delete("/api/tickets/1"))).andExpect(status().isNoContent());

            mvc.perform(as(admin, get("/api/audit-events").param("entityId", ticketId)))
                    .andExpect(jsonPath("$.content[*].action", containsInAnyOrder("TICKET_CREATED", "TICKET_DELETED")));
        }

        @Test
        void auditLogIsAdminOnlyAndPerCompany() throws Exception {
            mvc.perform(as(admin, get("/api/audit-events").param("entityType", "USER")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].action", hasItem("USER_CREATED")));
            mvc.perform(as(agent, get("/api/audit-events"))).andExpect(status().isForbidden());

            SignedUpTenant other = signup(mvc);
            mvc.perform(as(other.adminToken(), get("/api/audit-events").param("entityId", aliceId.toString())))
                    .andExpect(jsonPath("$.totalElements").value(0));
            mvc.perform(as(other.adminToken(), get("/api/audit-events")))
                    .andExpect(jsonPath("$.content[*].entityId", not(hasItem(aliceId.toString()))));
        }
    }

    // --- helpers -------------------------------------------------------------------------------

    private ResultActions createTicket(String token, String subject) throws Exception {
        return mvc.perform(as(token, post("/api/tickets")).contentType(MediaType.APPLICATION_JSON).content("""
                {"subject": "%s", "description": "Details about %s"}""".formatted(subject, subject)));
    }

    private ResultActions comment(String token, String body, boolean internal) throws Exception {
        return mvc.perform(as(token, post("/api/tickets/1/comments")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\": \"%s\", \"internal\": %s}".formatted(body, internal)));
    }

    private ResultActions setStatus(String status) throws Exception {
        return mvc.perform(as(agent, patch("/api/tickets/1")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\": \"%s\"}".formatted(status)));
    }
}
