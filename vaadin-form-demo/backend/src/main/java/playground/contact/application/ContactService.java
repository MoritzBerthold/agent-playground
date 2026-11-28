package playground.contact.application;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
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
        validate(submission);
        long id = contacts.save(toContact(submission)).getId();
        if (draftId != null) drafts.delete(draftId);
        return id;
    }

    private void validate(ContactSubmission submission) {
        Set<ConstraintViolation<ContactSubmission>> violations = validator.validate(submission);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }

    }

    @Transactional(readOnly = true)
    public Optional<ContactSubmission> find(long id) {
        return contacts.findById(id).map(Contact::submission);
    }

    @Transactional
    public boolean replace(long id, ContactSubmission submission) {
        return contacts.findLockedById(id).map(contact -> update(contact, submission)).orElse(false);
    }

    @Transactional
    public boolean patch(long id, JsonNode patch, boolean merge) {
        validatePatch(patch, merge);
        return contacts.findLockedById(id).map(contact -> {
            ObjectNode current = objectMapper.valueToTree(contact.submission());
            ObjectNode result = merge ? ContactPatch.applyMerge(current, patch) : ContactPatch.apply(current, patch);
            var updated = objectMapper.treeToValue(result, ContactSubmission.class);
            return update(contact, updated);
        }).orElse(false);
    }

    private boolean update(Contact contact, ContactSubmission submission) {
        validate(submission);
        contact.updateFrom(toContact(submission));
        return true;
    }

    @Transactional
    public boolean delete(long id) {
        var contact = contacts.findLockedById(id);
        contact.ifPresent(contacts::delete);
        return contact.isPresent();
    }

    @Transactional(readOnly = true)
    public Optional<JsonNode> getDraftPatch(UUID id) {
        return drafts.find(id).map(objectMapper::readTree);
    }

    @Transactional
    public void saveDraftPatch(UUID id, JsonNode patch) {
        if (!patch.isObject()) throw new IllegalArgumentException("Contact draft patch must be an object");
        drafts.save(id, objectMapper.writeValueAsString(patch));
    }

    @Transactional
    public int patchDraft(UUID id, int revision, JsonNode patch, boolean merge) {
        validatePatch(patch, merge);
        if (revision < 0) throw new IllegalArgumentException("Expected a nonnegative revision");
        var stored = drafts.lock(id).map(objectMapper::readTree);
        JsonNode draft = stored.orElseGet(objectMapper::createArrayNode);
        ArrayNode operations;
        if (draft instanceof ArrayNode array) operations = array;
        else if (ContactPatch.wrappedDraft(draft)) operations = (ArrayNode) draft.get("operations");
        else operations = objectMapper.createArrayNode();
        int size = operations.size();
        if (revision > size) throw new DraftConflict();
        ObjectNode blank = objectMapper.valueToTree(ContactSubmission.blankDraft());
        var base = ContactPatch.apply(blank, ContactPatch.wrappedDraft(draft) ? draft.get("legacy")
                : draft.isObject() ? draft : objectMapper.createArrayNode());
        var prefix = objectMapper.createArrayNode();
        for (int index = 0; index < revision; index++) prefix.add(operations.get(index));
        var current = ContactPatch.apply(base, prefix);
        var batch = merge ? ContactPatch.diff(current, ContactPatch.applyMerge(current, patch)) : (ArrayNode) patch;
        if (revision < size) {
            var suffix = objectMapper.createArrayNode();
            for (int index = revision; index < size; index++) suffix.add(operations.get(index));
            if (suffix.equals(batch)) return size;
            throw new DraftConflict();
        }
        ContactPatch.apply(current, batch);
        operations.addAll(batch);
        if (draft.isObject() && !ContactPatch.wrappedDraft(draft)) {
            draft = objectMapper.createObjectNode().set("legacy", draft).set("operations", operations);
        }
        String json = objectMapper.writeValueAsString(draft);
        if (stored.isPresent()) drafts.save(id, json);
        else {
            try {
                drafts.insert(id, json);
            } catch (DuplicateKeyException exception) {
                throw new DraftConflict();
            }
        }
        return operations.size();
    }

    private static void validatePatch(JsonNode patch, boolean merge) {
        if (merge ? !patch.isObject() : !patch.isArray()) {
            throw new IllegalArgumentException(merge ? "Expected a merge patch object" : "Expected a JSON patch array");
        }
    }

    @Transactional
    public boolean deleteDraft(UUID id) {
        return drafts.delete(id);
    }

    public static final class DraftConflict extends RuntimeException {}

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
