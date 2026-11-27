---
name: verify-contact-persistence
description: Verify that every bound input in the Angular and Vaadin contact forms reaches its H2 column after the outer save. Use when changing either form, the modal, the contact DTO, or the save path.
---

# Verify contact persistence

Every valid value assigned to a bound contact input and applied if it is in the modal must reach its corresponding H2 column when **Save contact** succeeds. A broken binding or mapper can show a saved contact ID after losing part of the submission.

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

Expect `Verified 7 bound inputs in both forms across 18 committed rows.` The command starts its own loopback frontend and backend, saves to a temporary Flyway-managed H2 database, reads committed rows through JDBC, and cleans up. Angular submits through HTTP and Vaadin calls the application service through the embedded form. Playwright and JDBC exercise the actual bindings and transaction across both frameworks without modeling how either framework implements data binding.

## Scope and failures

The verifier reconciles its independent label, DTO path, and column inventory with the schema's leaf paths and the visible inputs in each form and modal. For each frontend it runs one baseline with every field, a separate case changing each field to its second distinguishable value, and one save with the optional details omitted. It checks all seven columns in each committed row and matches row IDs to the outer save confirmations. All input values in this bound are short, valid ASCII strings that survive the service's normalization. The claim covers each rendered field with those assignments, one change at a time. Arbitrary strings, simultaneous changes to several baseline values, rejected drafts, and overlapping saves are outside this bound.

A column mismatch names the frontend, case, row ID, DTO path, and SQL column. Trace that path from the input to the modal draft and outer DTO, then through `ContactService.toContact` and the entity mapping. If an inventory assertion fails, inspect the rendered controls and DTO metadata before changing the label-to-column expectations. For an intentional field change, update the `fields` table in [verify.mjs](scripts/verify.mjs) using the intended mapping, with distinguishable values that satisfy the DTO rules.

In a scratch copy of the covered source, replace `address.city().strip()` with `address.street().strip()` in `ContactService.toContact`. A browser can apply `city-a`, save the outer form, and receive a contact ID while `contacts.mailing_city` contains `street-a`. The verifier must report that mismatch. Restore the scratch source and rerun the same command.

## Keep the check in sync

- [Angular contact form](../../../vaadin-form-demo/frontend/src/contact-form.ts) and [template](../../../vaadin-form-demo/frontend/src/contact-form.html) cover reactive bindings, `applyDetails`, and `save`. [ContactApi](../../../vaadin-form-demo/frontend/src/contact-api.ts) covers the schema and outer POST.
- [Vaadin ContactForm](../../../vaadin-form-demo/backend/src/main/java/playground/contact/ui/ContactForm.java) covers the record binders, `applyDetails`, and `saveContact`.
- [ContactSubmission](../../../vaadin-form-demo/backend/src/main/java/playground/contact/application/ContactSubmission.java), [ContactSchema](../../../vaadin-form-demo/backend/src/main/java/playground/contact/api/ContactSchema.java), and [ContactController](../../../vaadin-form-demo/backend/src/main/java/playground/contact/api/ContactController.java) cover the nested DTO, leaf inventory, and HTTP save entry point.
- [ContactService](../../../vaadin-form-demo/backend/src/main/java/playground/contact/application/ContactService.java), [Contact](../../../vaadin-form-demo/backend/src/main/java/playground/contact/persistence/Contact.java), and [Flyway migrations](../../../vaadin-form-demo/backend/src/main/resources/db/migration) cover validation, mapping, transaction, and stored columns.

The first verified source included uncommitted contact changes over base commit `f8f00c61f0dd8904d064c71c08fee253187fa689`. The exact verified `vaadin-form-demo` Git subtree was `1c40bc6956b7c9a196136757cff7fc19429f2f14`. Once those sources are committed, compare the covered files to that snapshot and use `git rev-parse <commit>:vaadin-form-demo` to identify the matching subtree. Advance the sync commit only after reviewing the covered paths and confirming the verifier still checks the intended property. Use `/maintain-formal-verification-skill` when those paths change without a recheck.
