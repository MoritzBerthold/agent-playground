package playground.contact;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:contact-service-test")
class ContactApiTest {
    @Autowired
    private WebApplicationContext context;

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
        mvc.perform(post("/api/contacts").param("draftId", draftId)
                        .contentType(MediaType.APPLICATION_JSON).content(invalid))
                .andExpect(status().isBadRequest());
        mvc.perform(get(draftPath))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Draft name"))
                .andExpect(jsonPath("$.email").value("incomplete"))
                .andExpect(jsonPath("$.preferences.priority").value(1.5));
        mvc.perform(post("/api/contacts").param("draftId", draftId).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Draft name","email":"draft@example.org"}
                                """))
                .andExpect(status().isCreated());
        mvc.perform(get(draftPath)).andExpect(status().isNotFound());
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
