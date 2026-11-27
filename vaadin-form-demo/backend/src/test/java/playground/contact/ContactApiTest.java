package playground.contact;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
    void publishesRulesForTheThreeContactFields() throws Exception {
        mvc.perform(get("/api/contacts/schema"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.fullName[0].kind").value("notBlank"))
                .andExpect(jsonPath("$.fields.fullName[0].message").value("Enter a full name."))
                .andExpect(jsonPath("$.fields.fullName[1].max").value(120))
                .andExpect(jsonPath("$.fields.email[1].kind").value("pattern"))
                .andExpect(jsonPath("$.fields.email[1].regexp").isString())
                .andExpect(jsonPath("$.fields.notes[0].max").value(2000));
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
    void reportsValidationByField() throws Exception {
        mvc.perform(post("/api/contacts").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":" ","email":"invalid"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.fullName").value("Enter a full name."))
                .andExpect(jsonPath("$.errors.email").value("Enter a valid email address."));
    }
}
