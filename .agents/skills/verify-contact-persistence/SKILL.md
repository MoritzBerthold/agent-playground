---
name: verify-contact-persistence
description: Verify that every bound input in the Angular and Vaadin contact forms reaches its H2 column after the outer save. Use when changing either form, the modal, the contact DTO, or the save path.
---

# Verify contact persistence

Every valid bound value in the contact draft must reach its H2 column, list position, or map entry when **Save contact** succeeds. Modal edits become part of the draft when the user applies them. A broken binding or mapper can show a saved contact ID after losing part of the submission.

## Run the check

From the repository root, use Node.js 24, JDK 21 or newer, and Maven 3.9. The check was verified with Node.js 24.22.3, JDK 25.0.2, and Maven 3.9.15. Install the locked packages and the Playwright 1.65.1 Chromium build in a fresh checkout.

```sh
npm ci --prefix vaadin-form-demo/frontend
npm ci --prefix .agents/skills/verify-contact-persistence
npm exec --prefix .agents/skills/verify-contact-persistence -- playwright install chromium
```

Run the verifier with no servers required.

```sh
node .agents/skills/verify-contact-persistence/scripts/verify.mjs
```

Expect `Verified 21 bound inputs in both forms across 48 committed rows.` The command starts its own loopback frontend and backend, saves to a temporary Flyway-managed H2 database, reads committed rows through JDBC, and cleans up. Angular submits through HTTP and Vaadin calls the application service through the embedded form.

## Scope and failures

The verifier compares its expected field inventory with the DTO schema and the visible inputs in every tab and the modal. In each frontend it saves a baseline with two phones, varies one bound input at a time, then saves with optional data omitted and with phones removed. It tests the four-phone limit and checks that a priority error prevents a save and opens the Preferences tab. It also applies a simulated AI edit, reloads its draft, undoes the edit, and checks that a successful save clears the source markers, undo history, and draft row. It matches outer save confirmations to H2 row IDs and checks scalar columns, exact phone and interest order, and reference keys and values. The bound uses fixed valid values for each input and one invalid priority. It covers two saved phone positions per contact and the supported reference keys.

A mismatch names the frontend, case, row ID, and affected field or collection. Trace the value from the input through the DTO, `ContactService.toContact`, and the entity mapping. For an inventory failure, inspect the rendered controls and DTO metadata before changing the expected mapping. When adding a field, declare its label, DTO path, intended destination, and two distinguishable values in the appropriate fixture. [Browser scenarios](scripts/scenarios.mjs)

In a scratch copy of the covered source, replace `address.city().strip()` with `address.street().strip()` in `ContactService.toContact`. A browser can apply `city-a`, save the outer form, and receive a contact ID while `contacts.mailing_city` contains `street-a`. The verifier must report that mismatch. Restore the scratch source and rerun the same command.

## Keep the check in sync

- Angular covers tabbed reactive bindings, `applyDetails`, and the outer `save`. [Contact form](../../../vaadin-form-demo/frontend/src/contact-form.ts) · [Template](../../../vaadin-form-demo/frontend/src/contact-form.html) · [ContactApi](../../../vaadin-form-demo/frontend/src/contact-api.ts)
- Vaadin covers tabbed binders, phone row lifecycle, `applyDetails`, and `saveContact`. [ContactForm](../../../vaadin-form-demo/backend/src/main/java/playground/contact/ui/ContactForm.java) · [ContactPhoneList](../../../vaadin-form-demo/backend/src/main/java/playground/contact/ui/ContactPhoneList.java)
- [ContactSubmission](../../../vaadin-form-demo/backend/src/main/java/playground/contact/application/ContactSubmission.java), [ContactSchema](../../../vaadin-form-demo/backend/src/main/java/playground/contact/api/ContactSchema.java), and [ContactController](../../../vaadin-form-demo/backend/src/main/java/playground/contact/api/ContactController.java) cover the nested DTO, leaf inventory, and HTTP save entry point.
- [ContactService](../../../vaadin-form-demo/backend/src/main/java/playground/contact/application/ContactService.java), [Contact](../../../vaadin-form-demo/backend/src/main/java/playground/contact/persistence/Contact.java), and [Flyway migrations](../../../vaadin-form-demo/backend/src/main/resources/db/migration) cover validation, mapping, transaction, and stored columns.

The first verified source included uncommitted contact changes over base commit `f8f00c61f0dd8904d064c71c08fee253187fa689`. The exact verified `vaadin-form-demo` Git subtree was `1c40bc6956b7c9a196136757cff7fc19429f2f14`. Once those sources are committed, compare the covered files to that snapshot and use `git rev-parse <commit>:vaadin-form-demo` to identify the matching subtree. Advance the sync commit only after reviewing the covered paths and confirming the verifier still checks the intended property. Use `/maintain-formal-verification-skill` when those paths change without a recheck.
