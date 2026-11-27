package playground.contact;

import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import playground.contact.application.ContactService;
import playground.contact.application.ContactSubmission;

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
                "  Ada Lovelace  ", "ada@example.org", "  First contact  "));

        assertThat(readContact(id))
                .isEqualTo(new SavedContact("Ada Lovelace", "ada@example.org", "First contact"));
    }

    @Test
    void acceptsBlankNotes() {
        long id = contacts.save(new ContactSubmission("Grace Hopper", "grace@example.org", "  "));

        assertThat(readContact(id))
                .isEqualTo(new SavedContact("Grace Hopper", "grace@example.org", null));
    }

    @Test
    void rejectsInvalidInputWithoutWritingARow() {
        assertThatThrownBy(() -> contacts.save(new ContactSubmission(
                " ", "not-an-email", "x".repeat(2001))))
                .isInstanceOfSatisfying(ConstraintViolationException.class, exception ->
                        assertThat(exception.getConstraintViolations())
                                .extracting(violation -> violation.getPropertyPath().toString())
                                .containsExactlyInAnyOrder("fullName", "email", "notes"));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM contacts WHERE email = ?", Long.class, "not-an-email"))
                .isZero();
    }

    private SavedContact readContact(long id) {
        return jdbc.queryForObject("SELECT full_name, email, notes FROM contacts WHERE id = ?",
                (row, index) -> new SavedContact(row.getString("full_name"), row.getString("email"),
                        row.getString("notes")),
                id);
    }

    private record SavedContact(String fullName, String email, String notes) {
    }
}
