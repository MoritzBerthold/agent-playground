package playground.contact.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ValidatorFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import playground.contact.application.ContactService;
import playground.contact.application.ContactSubmission;
import tools.jackson.databind.JsonNode;
import tools.jackson.core.JacksonException;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static playground.contact.api.ContactApiDocumentation.DRAFT_SCHEMA;
import static playground.contact.api.ContactApiDocumentation.LEGACY_DRAFT_SCHEMA;
import static playground.contact.api.ContactApiDocumentation.PATCH_BODY;

@RestController
@RequestMapping("/api/contacts")
public class ContactController {
    static final String MERGE_PATCH = "application/merge-patch+json";
    private final ContactService contacts;
    private final ContactSchema schema;

    public ContactController(ContactService contacts, ValidatorFactory validation) {
        this.contacts = contacts;
        this.schema = ContactSchema.from(validation);
    }

    @GetMapping("/schema")
    @Operation(summary = "Read field validation rules",
            description = "Returns rules keyed by DTO path. [] represents a list element, and .* represents map values.")
    ContactSchema schema() {
        return schema;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a contact", description = "A successful save deletes the supplied draft in the same transaction.")
    @ApiResponse(responseCode = "201", description = "Contact created")
    @ApiResponse(responseCode = "400", description = "Invalid contact or request",
            content = @Content(schema = @Schema(implementation = ValidationErrors.class)))
    SavedContact save(@RequestBody ContactSubmission submission,
                      @Parameter(description = "Optional draft to delete after saving")
                      @RequestParam(required = false) UUID draftId) {
        return new SavedContact(contacts.save(submission, draftId));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Read a saved contact")
    @ApiResponse(responseCode = "200", description = "Saved contact")
    @ApiResponse(responseCode = "400", description = "Invalid contact ID", content = @Content)
    @ApiResponse(responseCode = "404", description = "Contact not found", content = @Content)
    ResponseEntity<ContactSubmission> contact(@PathVariable long id) {
        return ResponseEntity.of(contacts.find(id));
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Replace a saved contact", description = "Replaces the complete contact. Omitted optional fields are cleared.")
    @ApiResponse(responseCode = "204", description = "Contact replaced", content = @Content)
    @ApiResponse(responseCode = "400", description = "Invalid contact or request",
            content = @Content(schema = @Schema(implementation = ValidationErrors.class)))
    @ApiResponse(responseCode = "404", description = "Contact not found", content = @Content)
    void replace(@PathVariable long id, @RequestBody ContactSubmission submission) {
        requireFound(contacts.replace(id, submission));
    }

    @PatchMapping(path = "/{id}", consumes = {"application/json", "application/json-patch+json", MERGE_PATCH})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Patch a saved contact", description = "Applies the batch to the saved contact and validates the result before committing.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(ref = PATCH_BODY))
    @ApiResponse(responseCode = "204", description = "Contact patched", content = @Content)
    @ApiResponse(responseCode = "400", description = "Malformed patch returns an empty response. An invalid resulting contact returns field errors.",
            content = @Content(schema = @Schema(implementation = ValidationErrors.class)))
    @ApiResponse(responseCode = "404", description = "Contact not found", content = @Content)
    @ApiResponse(responseCode = "415", description = "Unsupported patch media type", content = @Content)
    void patch(@PathVariable long id, @RequestBody JsonNode patch,
               @Parameter(hidden = true) @RequestHeader("Content-Type") String contentType) {
        requireFound(contacts.patch(id, patch, isMergePatch(contentType)));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a saved contact")
    @ApiResponse(responseCode = "204", description = "Contact deleted", content = @Content)
    @ApiResponse(responseCode = "400", description = "Invalid contact ID", content = @Content)
    @ApiResponse(responseCode = "404", description = "Contact not found", content = @Content)
    void delete(@PathVariable long id) {
        requireFound(contacts.delete(id));
    }

    @GetMapping("/drafts/{id}")
    @Operation(summary = "Read a draft", description = """
            Returns the operation log, a legacy object, or a legacy object with an operation log.
            Apply the legacy object over a blank contact when present, then replay the operations.
            The revision is the number of operations, or zero for an unmodified legacy object.
            """)
    @ApiResponse(responseCode = "200", description = "Stored draft",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = DRAFT_SCHEMA)))
    @ApiResponse(responseCode = "400", description = "Invalid draft UUID", content = @Content)
    @ApiResponse(responseCode = "404", description = "Draft not found", content = @Content)
    ResponseEntity<JsonNode> draft(@PathVariable UUID id) {
        return contacts.getDraftPatch(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/drafts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Store a legacy draft object", description = "Creates or replaces a draft with a JSON object. A legacy object starts at revision zero.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(ref = LEGACY_DRAFT_SCHEMA),
                            examples = @ExampleObject(value = "{\"fullName\":\"Draft contact\",\"notes\":\"In progress\"}"))))
    @ApiResponse(responseCode = "204", description = "Draft stored", content = @Content)
    @ApiResponse(responseCode = "400", description = "Invalid draft UUID or body is not a JSON object", content = @Content)
    void saveDraft(@PathVariable UUID id, @RequestBody JsonNode patch) {
        if (!patch.isObject()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        contacts.saveDraftPatch(id, patch);
    }

    @PatchMapping(path = "/drafts/{id}", consumes = {"application/json", "application/json-patch+json", MERGE_PATCH})
    @Operation(summary = "Append patch operations to a draft", description = """
            Use revision zero for a new draft. The response gives the operation count after the append.
            If a response is lost, retry the exact batch with its original revision. An identical batch
            already at the end of the log returns the same revision. A conflicting revision returns 409.
            Merge patches are converted to operations, so the revision counts the operations they produce.
            Draft edits may be incomplete. Final contact validation happens when saving the contact.
            """, requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(ref = PATCH_BODY))
    @ApiResponse(responseCode = "200", description = "Batch appended, or an identical retry accepted")
    @ApiResponse(responseCode = "400", description = "Invalid UUID, revision, or patch operation", content = @Content)
    @ApiResponse(responseCode = "409", description = "Draft revision conflict", content = @Content)
    @ApiResponse(responseCode = "415", description = "Unsupported patch media type", content = @Content)
    DraftRevision patchDraft(@PathVariable UUID id,
                             @Parameter(description = "Operation count before this batch", schema = @Schema(minimum = "0"))
                             @RequestParam int revision, @RequestBody JsonNode patch,
                             @Parameter(hidden = true) @RequestHeader("Content-Type") String contentType) {
        return new DraftRevision(contacts.patchDraft(id, revision, patch, isMergePatch(contentType)));
    }

    private static boolean isMergePatch(String value) {
        var media = MediaType.parseMediaType(value);
        String type = media.getType() + "/" + media.getSubtype();
        return MERGE_PATCH.equalsIgnoreCase(type);
    }

    @DeleteMapping("/drafts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Discard a draft")
    @ApiResponse(responseCode = "204", description = "Draft discarded", content = @Content)
    @ApiResponse(responseCode = "400", description = "Invalid draft UUID", content = @Content)
    @ApiResponse(responseCode = "404", description = "Draft not found", content = @Content)
    void deleteDraft(@PathVariable UUID id) {
        requireFound(contacts.deleteDraft(id));
    }

    private static void requireFound(boolean found) {
        if (!found) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler({IllegalArgumentException.class, JacksonException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    void invalidPatch() {
    }

    @ExceptionHandler(ContactService.DraftConflict.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    void draftConflict() {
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

    record DraftRevision(int revision) {
    }

    record ValidationErrors(Map<String, String> errors) {
    }
}
