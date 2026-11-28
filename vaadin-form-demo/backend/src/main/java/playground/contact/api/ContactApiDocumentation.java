package playground.contact.api;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

@Configuration(proxyBeanMethods = false)
class ContactApiDocumentation {
    static final String PATCH_BODY = "#/components/requestBodies/ContactPatch";
    static final String DRAFT_SCHEMA = "#/components/schemas/ContactDraft";
    static final String LEGACY_DRAFT_SCHEMA = "#/components/schemas/LegacyContactDraft";

    @Bean
    OpenAPI contactOpenApi() {
        var operations = new ComposedSchema()
                .addOneOfItem(operation("add", "value"))
                .addOneOfItem(operation("remove", null))
                .addOneOfItem(operation("replace", "value"))
                .addOneOfItem(operation("move", "from"));
        var patch = new ArraySchema().items(operations)
                .description("An ordered JSON Patch batch. The API supports add, remove, replace, and move.");
        var legacy = new ObjectSchema()
                .description("A legacy partial or full contact document applied over a blank contact. Drafts can contain incomplete values.");
        var snapshot = new ObjectSchema()
                .addProperty("legacy", ref(LEGACY_DRAFT_SCHEMA))
                .addProperty("operations", ref("#/components/schemas/ContactPatch"))
                .required(List.of("legacy", "operations"));
        var draft = new ComposedSchema()
                .addOneOfItem(ref("#/components/schemas/ContactPatch"))
                .addOneOfItem(snapshot)
                .addOneOfItem(new ComposedSchema().allOf(List.of(ref(LEGACY_DRAFT_SCHEMA)))
                        .not(new ObjectSchema().required(List.of("legacy", "operations"))));
        var body = new RequestBody().required(true).description("""
                In JSON Patch, operations run in order and array indexes are zero-based. A move removes the source first,
                then inserts at the destination. Use '-' to append with add or move. Escape '~' as '~0'
                and '/' as '~1' in property names. Supply non-root paths. A failed operation rejects the batch.
                JSON Merge Patch accepts an object and replaces arrays wholesale.
                """).content(new Content()
                .addMediaType("application/json-patch+json", patchMedia())
                .addMediaType("application/json", patchMedia())
                .addMediaType(ContactController.MERGE_PATCH, mergePatchMedia()));
        return new OpenAPI().info(new Info().title("Contact API").version("1.0")
                .description("Manage saved contacts and revisioned drafts for both the Angular and Vaadin forms."))
                .components(new Components()
                        .addSchemas("ContactPatch", patch)
                        .addSchemas("LegacyContactDraft", legacy)
                        .addSchemas("ContactDraft", draft)
                        .addRequestBodies("ContactPatch", body));
    }

    private static Schema<?> operation(String name, String payload) {
        var schema = new ObjectSchema()
                .addProperty("op", new StringSchema()._enum(List.of(name)))
                .addProperty("path", pointer())
                .required(payload == null ? List.of("op", "path") : List.of("op", "path", payload));
        if ("from".equals(payload)) schema.addProperty(payload, pointer());
        if ("value".equals(payload)) schema.addProperty(payload, new Schema<>().description("A JSON value, including null."));
        return schema;
    }

    private static Schema<?> pointer() {
        return new StringSchema().pattern("^(/(?:[^~/]|~[01])*)+$");
    }

    private static Schema<?> ref(String path) {
        return new Schema<>().$ref(path);
    }

    private static MediaType patchMedia() {
        return new MediaType().schema(ref("#/components/schemas/ContactPatch"))
                .addExamples("movePhone", example("Move the second phone to the first position",
                        Map.of("op", "move", "from", "/phones/1", "path", "/phones/0")))
                .addExamples("deletePhone", example("Delete the first phone", Map.of("op", "remove", "path", "/phones/0")))
                .addExamples("editPhoneNumber", example("Edit just the second phone number",
                        Map.of("op", "replace", "path", "/phones/1/number", "value", "+12025550123")))
                .addExamples("addPhone", example("Append a phone", Map.of("op", "add", "path", "/phones/-",
                        "value", Map.of("type", "MOBILE", "number", "+12025550123"))));
    }

    private static Example example(String summary, Map<String, ?> operation) {
        return new Example().summary(summary).value(List.of(operation));
    }

    private static MediaType mergePatchMedia() {
        var first = Map.of("type", "MOBILE", "number", "+12025550120");
        var second = Map.of("type", "WORK", "number", "+12025550121");
        return new MediaType().schema(new ObjectSchema().description("""
                JSON Merge Patch for a contact object. Omitted members are unchanged, null removes a member,
                and an array replaces the entire previous array. An empty array removes every row.
                """))
                .addExamples("movePhone", new Example().summary("Replace the phone array in the new order")
                        .value(Map.of("phones", List.of(second, first))))
                .addExamples("deletePhone", new Example().summary("Keep only the second phone")
                        .value(Map.of("phones", List.of(second))))
                .addExamples("clearPhones", new Example().summary("Remove every phone row")
                        .value(Map.of("phones", List.of())))
                .addExamples("removeNotes", new Example().summary("Remove notes")
                        .value(java.util.Collections.singletonMap("notes", null)));
    }
}
