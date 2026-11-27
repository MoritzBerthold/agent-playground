package playground.contact.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class ContactDraftRepository {
    private final JdbcTemplate jdbc;

    public ContactDraftRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<String> find(UUID id) {
        return jdbc.query("SELECT submission_json FROM contact_drafts WHERE id = ?",
                result -> result.next() ? Optional.of(result.getString(1)) : Optional.empty(), id);
    }

    public void save(UUID id, String submissionJson) {
        jdbc.update("MERGE INTO contact_drafts (id, submission_json) KEY (id) VALUES (?, ?)", id, submissionJson);
    }

    public void delete(UUID id) {
        jdbc.update("DELETE FROM contact_drafts WHERE id = ?", id);
    }
}
