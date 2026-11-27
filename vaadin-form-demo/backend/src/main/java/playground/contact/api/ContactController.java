package playground.contact.api;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ValidatorFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import playground.contact.application.ContactService;
import playground.contact.application.ContactSubmission;
import tools.jackson.databind.JsonNode;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/contacts")
public class ContactController {
    private final ContactService contacts;
    private final ContactSchema schema;

    public ContactController(ContactService contacts, ValidatorFactory validation) {
        this.contacts = contacts;
        this.schema = ContactSchema.from(validation);
    }

    @GetMapping("/schema")
    ContactSchema schema() {
        return schema;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    SavedContact save(@RequestBody ContactSubmission submission, @RequestParam(required = false) UUID draftId) {
        return new SavedContact(contacts.save(submission, draftId));
    }

    @GetMapping("/drafts/{id}")
    ResponseEntity<JsonNode> draft(@PathVariable UUID id) {
        return contacts.getDraftJson(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/drafts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveDraft(@PathVariable UUID id, @RequestBody JsonNode submission) {
        if (!submission.isObject()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        contacts.saveDraftJson(id, submission);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ValidationErrors invalidSubmission(ConstraintViolationException exception) {
        Map<String, String> errors = new LinkedHashMap<>();
        exception.getConstraintViolations().stream()
                .sorted(Comparator.comparing(violation ->
                        violation.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName()))
                .forEach(violation -> errors.putIfAbsent(
                        violation.getPropertyPath().toString(), violation.getMessage()));
        return new ValidationErrors(errors);
    }

    record SavedContact(long id) {
    }

    record ValidationErrors(Map<String, String> errors) {
    }
}
