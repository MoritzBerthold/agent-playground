# Angular and Vaadin contact form

The Angular page has two contact forms. One uses Angular controls. The other embeds Vaadin Flow as a web component. Both save the same contact DTO through the same service to a file-backed H2 database.

## Run locally

Use JDK 21 or newer, Maven 3.9, and Node.js 24.

1. Start Spring Boot and Vaadin from `vaadin-form-demo/backend`.

   ```sh
   mvn spring-boot:run
   ```

   Vaadin builds its browser bundle on the first run.

2. Start Angular from `vaadin-form-demo/frontend`.

   ```sh
   npm ci
   npm start
   ```

3. Open [http://127.0.0.1:4200/](http://127.0.0.1:4200/), fill in either form, and select **Save contact**. The form displays the contact ID after the transaction commits.

Both forms have the same tabs:

| Tab | Inputs |
| --- | --- |
| Profile | Name, multiline notes, and an optional details modal for organization and mailing address |
| Reachability | Email and an ordered list of up to four phone numbers with a type for each number |
| Preferences | Preferred channel, contact window, email opt-in, optional date and priority, and a list of selected interests |
| References | Optional CRM and member IDs stored in a map under their respective keys |

**Apply changes** validates the modal and copies the details into the outer form. **Cancel** or Escape discards edits made since opening the modal. **Save contact** validates all tabs and writes the entire submission to the database. When validation fails, the form opens a tab with an error.

Choose a field and use **Simulated AI chat** to submit a proposed value. Both editors display JSON Patch operations and label edited fields by source. Autosave appends operations to the draft in H2. Moving a phone sends its source and destination paths. Deleting a phone sends only its path, and editing a phone number sends only the changed number. Reloading the same tab replays the draft and restores undo and redo history from browser session storage. **Save contact** creates the contact, deletes its draft, and clears the change markers and history.

Use **Reset draft** to discard the current draft and start with a blank form. Confirming the reset deletes the stored draft and clears the form, change indicators, and undo history. Reset is also available when the draft cannot be restored.

Angular and Vaadin both call `/vaadin/api/contacts`. `POST /` creates a contact. `GET /{id}`, `PUT /{id}`, `PATCH /{id}`, and `DELETE /{id}` read, replace, patch, and delete one saved contact. `GET /drafts/{id}` reads a draft, `PATCH /drafts/{id}?revision=N` appends a batch starting at the current operation count, and `DELETE /drafts/{id}` discards it. For example, `[{"op":"move","from":"/phones/1","path":"/phones/0"}]` moves the second phone to the first position. PATCH supports `add`, `remove`, `replace`, and `move` with JSON Pointer paths. Existing object drafts still load, and the original draft PUT endpoint remains available.

Open [Swagger UI](http://127.0.0.1:18080/vaadin/swagger-ui/index.html) to try the API, or fetch the generated [OpenAPI JSON](http://127.0.0.1:18080/vaadin/v3/api-docs) or [YAML](http://127.0.0.1:18080/vaadin/v3/api-docs.yaml). Springdoc discovers routes and models at runtime. The controller and `ContactApiDocumentation` supply the patch examples, response details, and legacy draft formats.

Both PATCH endpoints accept JSON Merge Patch (RFC 7386, superseded by RFC 7396) as `application/merge-patch+json`. Merge Patch leaves omitted members alone, deletes object members set to `null`, and replaces an array with the array sent in the request. Send `{"phones":[]}` to clear the list. A saved contact is validated before the patch commits. For drafts, the response revision counts the JSON Patch operations produced by the merge, and both formats can be used on the same draft.

From the repository root, run the patch-only and browser benchmarks with:

```sh
node vaadin-form-demo/benchmarks/patch.mjs
node .agents/skills/verify-contact-persistence/scripts/verify.mjs --benchmark
```

The patch-only benchmark measures JavaScript generation and application separately and reports UTF-8 JSON payload sizes. The browser benchmark opens fresh Angular and Vaadin drafts, edits, moves, and deletes phone rows, and verifies the form and persisted values after each edit. Both arms use their real form bindings. The benchmark intercepts the resulting JSON Patch and translates it to Merge Patch only in the merge arm, so the UI numbers include that adapter as well as browser, autosave, API, and database work. The report separates adapter and HTTP time. It uses loopback, development builds, temporary H2, one active editor, one warmup, and seven measured rounds per arm.

Angular serves the page and proxies `/vaadin/**` to Spring Boot on port 18080. Keep the API paths, exporter module, and Vaadin session traffic on that same origin. For a deployed Angular build, configure this route in the reverse proxy that serves the Angular assets.

The database file is `backend/data/contacts.mv.db` when you start the backend from its directory.

## Layer responsibilities

| Layer | Responsibility |
| --- | --- |
| Angular | Hosts `<contact-form>`. Typed reactive controls bind the outer form and modal draft. Validators come from the contact schema, and the outer form submits the DTO over HTTP. |
| Vaadin | Uses `BeanValidationBinder` to bind inputs to DTO records and validate them. The outer form submits the assembled DTO directly to the application service. |
| HTTP adapter | Exports Jakarta constraint metadata at `GET /vaadin/api/contacts/schema`. Sends `POST /vaadin/api/contacts` to the same application service Vaadin calls. |
| Application service | Validates the DTO, maps it to the entity, and owns the transaction. Returns the generated ID. |
| Mapper | Explicitly translates editable fields from the DTO into the persistence entity. Keeps field-level transformations easy to review and test. |
| Persistence | Spring Data writes the JPA entity. Flyway owns the schema, including column sizes and required columns. |

`ContactSubmission` and its nested records own validation rules and messages for both forms. The Angular schema exports rules under dotted property paths, with `[]` for list elements and `.*` for map values. It supports `@NotBlank`, `@NotNull`, `@Size`, `@Min`, `@Max`, and JavaScript-compatible `@Pattern` expressions. The email pattern accepts ordinary ASCII email addresses for the demo.

When adding a field, update both form bindings, the DTO, the mapper, and the migration together. Assert the committed column value in the integration test. Keep JPA entities inside the backend and keep transaction handling in the application service.

## Verify a save

Run `mvn test` from `vaadin-form-demo/backend`. The persistence test calls the application service and queries the committed columns independently. The [contact persistence skill](../.agents/skills/verify-contact-persistence/SKILL.md) drives both forms in Chromium and checks the committed contact, list, and map rows.
