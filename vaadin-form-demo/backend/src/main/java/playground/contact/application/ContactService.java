package playground.contact.application;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import playground.contact.persistence.ContactDraftRepository;
import playground.contact.persistence.Contact;
import playground.contact.persistence.ContactRepository;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ContactService {
    private final ContactRepository contacts;
    private final ContactDraftRepository drafts;
    private final Validator validator;
    private final ObjectMapper objectMapper;

    public ContactService(ContactRepository contacts, ContactDraftRepository drafts, Validator validator,
                          ObjectMapper objectMapper) {
        this.contacts = contacts;
        this.drafts = drafts;
        this.validator = validator;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public long save(ContactSubmission submission) {
        return save(submission, null);
    }

    @Transactional
    public long save(ContactSubmission submission, UUID draftId) {
        Set<ConstraintViolation<ContactSubmission>> violations = validator.validate(submission);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }

        long id = contacts.save(toContact(submission)).getId();
        if (draftId != null) {
            drafts.delete(draftId);
        }
        return id;
    }

    @Transactional(readOnly = true)
    public Optional<ContactSubmission> getDraft(UUID id) {
        return drafts.find(id).map(json -> {
            try {
                return objectMapper.readValue(json, ContactSubmission.class);
            } catch (JacksonException exception) {
                throw new IllegalStateException("Stored contact draft is invalid", exception);
            }
        });
    }

    @Transactional
    public void saveDraft(UUID id, ContactSubmission submission) {
        try {
            drafts.save(id, objectMapper.writeValueAsString(submission));
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("Contact draft cannot be serialized", exception);
        }
    }

    @Transactional(readOnly = true)
    public Optional<JsonNode> getDraftJson(UUID id) {
        return drafts.find(id).map(objectMapper::readTree);
    }

    @Transactional
    public void saveDraftJson(UUID id, JsonNode submission) {
        drafts.save(id, objectMapper.writeValueAsString(submission));
    }

    private static Contact toContact(ContactSubmission submission) {
        var details = submission.details();
        Contact.Details storedDetails = null;
        if (details != null) {
            var address = details.mailingAddress();
            storedDetails = new Contact.Details(stripToNull(details.organization()), address.street().strip(),
                    address.city().strip(), address.postalCode().strip());
        }
        var preferences = submission.preferences();
        var storedPreferences = preferences == null ? null : new Contact.Preferences(preferences.preferredChannel().name(),
                preferences.contactWindow().name(), Boolean.TRUE.equals(preferences.emailUpdates()),
                preferences.followUpDate(), preferences.priority());
        var interests = preferences == null || preferences.interests() == null ? List.<String>of()
                : preferences.interests().stream().map(Enum::name).toList();
        var phones = submission.phones() == null ? List.<Contact.Phone>of() : submission.phones().stream()
                .map(phone -> new Contact.Phone(phone.type().name(), phone.number().strip())).toList();
        var references = submission.references() == null ? Map.<String, String>of() : submission.references().entrySet().stream()
                .collect(Collectors.toMap(entry -> entry.getKey().name(), entry -> entry.getValue().strip()));
        return new Contact(submission.fullName().strip(), submission.email(), stripToNull(submission.notes()),
                storedDetails, storedPreferences, phones, interests, references);
    }

    private static String stripToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
