package playground.contact;

import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import playground.contact.application.ContactService;
import playground.contact.application.ContactSubmission;
import playground.contact.application.ContactSubmission.ContactDetails;
import playground.contact.application.ContactSubmission.MailingAddress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:contact-service-test")
class ContactServiceTest {
    @Autowired
    private ContactService contacts;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void savesNormalizedContactAndReturnsItsCommittedId() {
        long id = contacts.save(new ContactSubmission(
                "  Ada Lovelace  ", "ada@example.org", "  First contact  ",
                new ContactDetails("  Analytics  ", new MailingAddress("  1 Main Street  ", " London ", " SW1A 1AA ")),
                null, null, null));

        assertThat(readContact(id))
                .isEqualTo(new SavedContact("Ada Lovelace", "ada@example.org", "First contact",
                        "Analytics", "1 Main Street", "London", "SW1A 1AA"));
    }

    @Test
    void acceptsBlankNotesAndAbsentDetails() {
        long id = contacts.save(new ContactSubmission("Grace Hopper", "grace@example.org", "  ", null, null, null, null));

        assertThat(readContact(id))
                .isEqualTo(new SavedContact("Grace Hopper", "grace@example.org", null, null, null, null, null));
    }

    @Test
    void rejectsInvalidInputWithoutWritingARow() {
        assertThatThrownBy(() -> contacts.save(new ContactSubmission(
                " ", "not-an-email", "x".repeat(2001),
                new ContactDetails("x".repeat(121), new MailingAddress(" ", "London", "SW1A 1AA")),
                null, null, null)))
                .isInstanceOfSatisfying(ConstraintViolationException.class, exception ->
                        assertThat(exception.getConstraintViolations())
                                .extracting(violation -> violation.getPropertyPath().toString())
                                .containsExactlyInAnyOrder("fullName", "email", "notes",
                                        "details.organization", "details.mailingAddress.street"));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM contacts WHERE email = ?", Long.class, "not-an-email"))
                .isZero();
    }

    private SavedContact readContact(long id) {
        return jdbc.queryForObject("""
                        SELECT full_name, email, notes, organization, mailing_street, mailing_city, mailing_postal_code
                        FROM contacts WHERE id = ?
                        """,
                (row, index) -> new SavedContact(row.getString("full_name"), row.getString("email"),
                        row.getString("notes"), row.getString("organization"), row.getString("mailing_street"),
                        row.getString("mailing_city"), row.getString("mailing_postal_code")),
                id);
    }

    private record SavedContact(String fullName, String email, String notes, String organization,
                                String street, String city, String postalCode) {
    }
}
