package playground.contact;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.HashSet;
import java.util.Locale;
import java.util.UUID;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:contact-service-test")
class ContactApiTest {
    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ObjectMapper json;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void publishesRulesForOuterAndModalFields() throws Exception {
        mvc.perform(get("/api/contacts/schema"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.fullName[0].kind").value("notBlank"))
                .andExpect(jsonPath("$.fields.fullName[0].message").value("Enter a full name."))
                .andExpect(jsonPath("$.fields.fullName[1].max").value(120))
                .andExpect(jsonPath("$.fields.email[1].kind").value("pattern"))
                .andExpect(jsonPath("$.fields.email[1].regexp").isString())
                .andExpect(jsonPath("$.fields.notes[0].max").value(2000))
                .andExpect(jsonPath("$.fields['details.organization'][0].max").value(120))
                .andExpect(jsonPath("$.fields['details.mailingAddress'][0].kind").value("notNull"))
                .andExpect(jsonPath("$.fields['details.mailingAddress.street'][0].message").value("Enter a street address."))
                .andExpect(jsonPath("$.fields['details.mailingAddress.city'][0].kind").value("notBlank"))
                .andExpect(jsonPath("$.fields['details.mailingAddress.postalCode'][1].max").value(20))
                .andExpect(jsonPath("$.fields.phones[0].max").value(4))
                .andExpect(jsonPath("$.fields['phones[].number'][1].kind").value("pattern"))
                .andExpect(jsonPath("$.fields['preferences.priority'][0].value").value(5))
                .andExpect(jsonPath("$.fields['references.*'][1].max").value(80));
    }

    @Test
    void generatesOpenApiForEveryContactRouteWithSharedPatchExamples() throws Exception {
        var response = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
        var spec = json.readTree(response.getResponse().getContentAsString());
        var expected = new HashSet<String>();
        context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class)
                .getHandlerMethods().forEach((mapping, handler) -> {
                    for (String path : mapping.getPatternValues()) {
                        if (path.startsWith("/api/contacts")) {
                            mapping.getMethodsCondition().getMethods().forEach(method ->
                                    expected.add(method.name().toLowerCase(Locale.ROOT) + " " + path));
                        }
                    }
                });
        var actual = new HashSet<String>();
        spec.path("paths").properties().forEach(path -> path.getValue().properties().forEach(method ->
                actual.add(method.getKey() + " " + path.getKey())));
        assertTrue(expected.size() >= 10);
        assertEquals(expected, actual);

        for (String path : new String[]{"/api/contacts/{id}", "/api/contacts/drafts/{id}"}) {
            assertEquals("#/components/requestBodies/ContactPatch",
                    spec.path("paths").path(path).path("patch").path("requestBody").path("$ref").asString());
        }
        var media = spec.at("/components/requestBodies/ContactPatch/content/application~1json-patch+json");
        assertEquals("move", media.at("/examples/movePhone/value/0/op").asString());
        assertEquals("/phones/1", media.at("/examples/movePhone/value/0/from").asString());
        assertEquals("remove", media.at("/examples/deletePhone/value/0/op").asString());
        var merge = spec.at("/components/requestBodies/ContactPatch/content/application~1merge-patch+json");
        assertEquals(2, merge.at("/examples/movePhone/value/phones").size());
        assertEquals(1, merge.at("/examples/deletePhone/value/phones").size());
        assertTrue(spec.at("/components/schemas/ContactPatch/items/oneOf").size() == 4);
        assertTrue(spec.path("paths").path("/api/contacts/drafts/{id}").at("/patch/responses/409").isObject());
        assertTrue(spec.path("paths").path("/api/contacts").at("/post/responses/201/content/application~1json/schema").isObject());
        assertTrue(spec.path("paths").path("/api/contacts/drafts/{id}").at("/patch/responses/200/content/application~1json/schema").isObject());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs.yaml")).andExpect(status().isOk());
    }

    @Test
    void returnsTheSavedId() throws Exception {
        mvc.perform(post("/api/contacts").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Katherine Johnson","email":"katherine@example.org"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber());
    }

    @Test
    void autosavesIncompleteDraftAndRemovesItOnlyOnSuccessfulSave() throws Exception {
        String draftId = UUID.randomUUID().toString();
        String draftPath = "/api/contacts/drafts/" + draftId;
        String invalid = """
                {"fullName":"Draft name","email":"incomplete","preferences":{"priority":1.5}}
                """;
        mvc.perform(put(draftPath).contentType(MediaType.APPLICATION_JSON).content(invalid))
                .andExpect(status().isNoContent());
        assertEquals(json.readTree(invalid), json.readTree(jdbc.queryForObject(
                "SELECT submission_json FROM contact_drafts WHERE id = ?", String.class, UUID.fromString(draftId))));
        mvc.perform(post("/api/contacts").param("draftId", draftId)
                        .contentType(MediaType.APPLICATION_JSON).content(invalid))
                .andExpect(status().isBadRequest());
        mvc.perform(get(draftPath))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Draft name"))
                .andExpect(jsonPath("$.email").value("incomplete"))
                .andExpect(jsonPath("$.preferences.priority").value(1.5));
        mvc.perform(patch(draftPath).param("revision", "0").contentType("application/json-patch+json").content("""
                [{"op":"replace","path":"/notes","value":"Continued draft"}]
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1));
        mvc.perform(get(draftPath)).andExpect(status().isOk())
                .andExpect(jsonPath("$.legacy.fullName").value("Draft name"))
                .andExpect(jsonPath("$.operations[0].value").value("Continued draft"));
        mvc.perform(post("/api/contacts").param("draftId", draftId).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Draft name","email":"draft@example.org"}
                                """))
                .andExpect(status().isCreated());
        mvc.perform(get(draftPath)).andExpect(status().isNotFound());
    }

    @Test
    void appendsArrayOperationsAndRetriesTheSameDraftBatchOnce() throws Exception {
        var id = UUID.randomUUID();
        String path = "/api/contacts/drafts/" + id;
        String add = """
                [{"op":"add","path":"/phones/0","value":{"type":"HOME","number":"12345"}},
                 {"op":"add","path":"/phones/1","value":{"type":"WORK","number":"67890"}}]
                """;
        String move = """
                [{"op":"move","from":"/phones/1","path":"/phones/0"}]
                """;
        String remove = """
                [{"op":"remove","path":"/phones/1"}]
                """;
        mvc.perform(patch(path).param("revision", "0").contentType("application/json-patch+json").content(add))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2));
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(patch(path).param("revision", "2").contentType("application/json-patch+json").content(move))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(3));
        }
        mvc.perform(patch(path).param("revision", "2").contentType(MediaType.APPLICATION_JSON).content(remove))
                .andExpect(status().isConflict());
        mvc.perform(patch(path).param("revision", "3").contentType(MediaType.APPLICATION_JSON).content(remove))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(4));
        var expected = json.createArrayNode().addAll((tools.jackson.databind.node.ArrayNode) json.readTree(add));
        expected.add(json.readTree(move).get(0)).add(json.readTree(remove).get(0));
        assertEquals(expected, json.readTree(jdbc.queryForObject(
                "SELECT submission_json FROM contact_drafts WHERE id = ?", String.class, id)));
        mvc.perform(delete(path)).andExpect(status().isNoContent());
        mvc.perform(get(path)).andExpect(status().isNotFound());
    }

    @Test
    void readsReplacesPatchesAndDeletesAContact() throws Exception {
        String contact = """
                {"fullName":"Phone owner","email":"owner@example.test",
                 "phones":[{"type":"HOME","number":"12345"},{"type":"WORK","number":"67890"}]}
                """;
        var created = mvc.perform(post("/api/contacts").contentType(MediaType.APPLICATION_JSON).content(contact))
                .andExpect(status().isCreated()).andReturn();
        String path = "/api/contacts/" + json.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content(contact.replace("Phone owner", "New name")))
                .andExpect(status().isNoContent());
        mvc.perform(patch(path).contentType("application/json-patch+json").content("""
                [{"op":"move","from":"/phones/1","path":"/phones/0"},
                 {"op":"remove","path":"/phones/1"}]
                """)).andExpect(status().isNoContent());
        mvc.perform(patch(path).contentType(MediaType.APPLICATION_JSON).content("""
                [{"op":"remove","path":"/phones/0"},{"op":"remove","path":"/phones/7"}]
                """)).andExpect(status().isBadRequest());
        mvc.perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("New name"))
                .andExpect(jsonPath("$.phones.length()").value(1))
                .andExpect(jsonPath("$.phones[0].number").value("67890"));
        mvc.perform(delete(path)).andExpect(status().isNoContent());
        mvc.perform(get(path)).andExpect(status().isNotFound());
    }

    @Test
    void mergePatchReplacesArraysRemovesMembersAndPreservesOtherFields() throws Exception {
        var created = mvc.perform(post("/api/contacts").contentType(MediaType.APPLICATION_JSON).content("""
                {"fullName":"Merge owner","email":"owner@example.test","notes":"Delete me",
                 "phones":[{"type":"HOME","number":"12345"},{"type":"WORK","number":"67890"}]}
                """)).andExpect(status().isCreated()).andReturn();
        String path = "/api/contacts/" + json.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(patch(path).contentType("application/merge-patch+json").content("""
                {"notes":null,"phones":[{"type":"WORK","number":"67890"}]}
                """)).andExpect(status().isNoContent());
        mvc.perform(patch(path).contentType("application/merge-patch+json").content("""
                {"email":null,"fullName":"Should not persist"}
                """)).andExpect(status().isBadRequest());
        mvc.perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Merge owner"))
                .andExpect(jsonPath("$.notes").doesNotExist())
                .andExpect(jsonPath("$.phones.length()").value(1))
                .andExpect(jsonPath("$.phones[0].number").value("67890"));
        mvc.perform(delete(path)).andExpect(status().isNoContent());
    }

    @Test
    void mergeDraftSharesTheOperationLogAndSupportsAnIdenticalRetry() throws Exception {
        String path = "/api/contacts/drafts/" + UUID.randomUUID();
        mvc.perform(patch(path).param("revision", "0").contentType("application/merge-patch+json").content("""
                {"phones":[{"type":"HOME","number":"12345"},{"type":"WORK","number":"67890"}]}
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2));
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(patch(path).param("revision", "2").contentType("application/merge-patch+json").content("""
                    {"phones":[{"type":"WORK","number":"67890"},{"type":"HOME","number":"12345"}]}
                    """)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(3));
        }
        mvc.perform(patch(path).param("revision", "2").contentType("application/merge-patch+json").content("""
                {"notes":null}
                """)).andExpect(status().isConflict());
        mvc.perform(patch(path).param("revision", "3").contentType("application/json-patch+json").content("""
                [{"op":"remove","path":"/phones/1"}]
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(4));
        mvc.perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$[2].op").value("move"))
                .andExpect(jsonPath("$[3].op").value("remove"));
        mvc.perform(delete(path)).andExpect(status().isNoContent());
    }

    @Test
    void reportsValidationByField() throws Exception {
        mvc.perform(post("/api/contacts").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":" ","email":"invalid"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.fullName").value("Enter a full name."))
                .andExpect(jsonPath("$.errors.email").value("Enter a valid email address."));
    }

    @Test
    void reportsValidationByNestedField() throws Exception {
        mvc.perform(post("/api/contacts").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Katherine Johnson","email":"katherine@example.org",
                                 "details":{"mailingAddress":{"street":"1 Main Street","city":" ","postalCode":""}}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['details.mailingAddress.city']").value("Enter a city."))
                .andExpect(jsonPath("$.errors['details.mailingAddress.postalCode']").value("Enter a postal code."));
    }

    @Test
    void requiresAMailingAddressWhenDetailsAreSupplied() throws Exception {
        mvc.perform(post("/api/contacts").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Katherine Johnson","email":"katherine@example.org",
                                 "details":{"organization":"NASA"}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['details.mailingAddress']").value("Enter a mailing address."));
    }

    @Test
    void reportsIndexedPhoneAndKeyedReferenceErrors() throws Exception {
        mvc.perform(post("/api/contacts").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Katherine Johnson","email":"katherine@example.org",
                                 "phones":[{"type":"WORK","number":"oops"},null],
                                 "preferences":{"preferredChannel":"EMAIL","contactWindow":"ANYTIME","priority":6},
                                 "references":{"CRM_ID":" "}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['phones[0].number']").value("Enter a valid phone number."))
                .andExpect(jsonPath("$.errors['phones[1].<list element>']").isString())
                .andExpect(jsonPath("$.errors['preferences.priority']").value("Use a priority of at most 5."))
                .andExpect(jsonPath("$.errors['references[CRM_ID].<map value>']").value("Enter a reference value."));
    }
}
