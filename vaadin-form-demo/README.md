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

Angular serves the page and proxies `/vaadin/**` to Spring Boot on port 18080. Keep the API paths, exporter module, and Vaadin session traffic on that same origin. For a deployed Angular build, configure this route in the reverse proxy that serves the Angular assets.

The database file is `backend/data/contacts.mv.db` when you start the backend from its directory.

## Layer responsibilities

| Layer | Responsibility |
| --- | --- |
| Angular | Hosts `<contact-form>`. The native Angular form builds reactive validators from the contact schema and submits the DTO over HTTP. |
| Vaadin | Uses Binder to run the DTO's Jakarta constraints at the field level. Submits the DTO directly to the application service. |
| HTTP adapter | Exports Jakarta constraint metadata at `GET /vaadin/api/contacts/schema`. Sends `POST /vaadin/api/contacts` to the same application service Vaadin calls. |
| Application service | Validates the DTO, maps it to the entity, and owns the transaction. Returns the generated ID. |
| Mapper | Explicitly translates editable fields from the DTO into the persistence entity. Keeps field-level transformations easy to review and test. |
| Persistence | Spring Data writes the JPA entity. Flyway owns the schema, including column sizes and required columns. |

`ContactSubmission` owns validation rules and messages for both forms. Change its Jakarta annotations to change a constraint. The Angular schema supports `@NotBlank`, `@Size`, and JavaScript-compatible `@Pattern` expressions. The email pattern accepts ordinary ASCII email addresses for the demo.

When adding a field, update both form bindings, the DTO, the mapper, and the migration together. Assert the committed column value in the integration test. Keep JPA entities inside the backend and keep transaction handling in the application service.

## Verify a save

Run `mvn test` from `vaadin-form-demo/backend`. The persistence test calls the application service and queries the committed columns independently.
