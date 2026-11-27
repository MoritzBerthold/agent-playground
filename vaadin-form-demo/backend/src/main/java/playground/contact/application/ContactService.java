package playground.contact.application;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import playground.contact.persistence.Contact;
import playground.contact.persistence.ContactRepository;

import java.util.Set;

@Service
public class ContactService {
    private final ContactRepository contacts;
    private final Validator validator;

    public ContactService(ContactRepository contacts, Validator validator) {
        this.contacts = contacts;
        this.validator = validator;
    }

    @Transactional
    public long save(ContactSubmission submission) {
        Set<ConstraintViolation<ContactSubmission>> violations = validator.validate(submission);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }

        return contacts.save(toContact(submission)).getId();
    }

    private static Contact toContact(ContactSubmission submission) {
        String notes = submission.notes();
        return new Contact(submission.fullName().strip(), submission.email(),
                notes == null || notes.isBlank() ? null : notes.strip());
    }
}
