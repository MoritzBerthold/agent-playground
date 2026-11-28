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

Expect `Verified 21 bound inputs in both forms across 48 committed rows.` The command starts its own loopback frontend and backend, saves to a temporary Flyway-managed H2 database, reads committed rows through JDBC, and cleans up. Both editors use the same HTTP API for drafts and final saves.

The command also checks Merge Patch draft replay and full draft reset in both editors. It reports those results alongside the 48 committed rows and the draft cleanup check.

## Scope and failures

The verifier compares its expected field inventory with the DTO schema and the visible inputs in every tab and the modal. In each frontend it saves a baseline with two phones, varies one bound input at a time, then saves with optional data omitted and with the two phones reordered. It exercises both move directions, the four-phone limit, undo and redo of moves and deletions, and undo after reloading a draft whose saved phone list is empty. It checks that an invalid priority or oversized reference prevents a save and opens the corresponding tab. It applies a simulated AI edit and checks history and change attribution across reloads. A successful save must clear the change indicators, both history stacks, and the draft row.

The verifier observes both editors sending the move and delete to the draft HTTP PATCH endpoint. It checks the JSON Patch media type, revision, single positional operation, and reply, then reads the draft back to confirm that the operation was appended. It also checks that draft operations omit untouched fields, including preference defaults, and that undo restores the list after a reload following the last deletion.

Merge Patch adds an entry path to the same draft log. For each editor the verifier seeds three phones and a note with `application/merge-patch+json`, then sends a replacement array with two phones in a different order and `notes: null`. It checks the stored move and removal operations, the accepted identical retry, and rejection of a conflicting stale revision. It opens the draft without browser history, checks the rendered phones and blank note, then checks that editing the note writes exactly one JSON Patch operation. Loading the draft must preserve the deletion until the user edits the field.

The reset scenario checks that cancelling or rejecting DELETE preserves edits and that a successful reset clears the displayed values, history, change indicators, stored draft, and browser journal. It reloads the blank form and separately checks that reset can recover from an unreadable draft.

For every successful save, the verifier checks that the browser uses the shared POST endpoint with its active draft ID and displays the contact ID returned by that request. It then checks scalar columns, exact phone and interest order, and reference keys and values in H2. It uses fixed fixtures, covers two saved phone positions per contact and the two supported reference keys, and runs in one Chromium browser. Other list permutations, duplicate phone values, concurrent tabs, validation boundaries beyond the fixtures, and saved-contact PUT, PATCH, and DELETE are outside the browser check.

A mismatch names the frontend, case, row ID, and affected field or collection. Trace the value from the input through the DTO, `ContactService.toContact`, and the entity mapping. For an inventory failure, inspect the rendered controls and DTO metadata before changing the expected mapping. When adding a field, declare its label, DTO path, intended destination, and two distinguishable values in the appropriate fixture. [Browser scenarios](scripts/scenarios.mjs)

In a scratch copy of the covered source, replace `address.city().strip()` with `address.street().strip()` in `ContactService.toContact`. A browser can apply `city-a`, save the outer form, and receive a contact ID while `contacts.mailing_city` contains `street-a`. The verifier must report that mismatch. Restore the scratch source and rerun the same command.

To check that the phone-order scenario can catch a broken move, keep the moved row at its original index in both the backing list and the rendered layout in a scratch copy of `ContactPhoneList.movePhone`. The first move must fail the phone-order assertion.

For draft patch coverage, change `ContactPatch.diff` in a scratch copy to emit a `replace` of the entire phone list when two phone rows swap. The request assertion must reject the body even though the resulting list order would be correct.

For Merge Patch coverage, make `ContactPatch.mergeObject` ignore null-valued members in a scratch copy. The stored-operation assertion must reject the missing `remove /notes`. To reproduce the Vaadin regression from `3fa0923`, let `restoreDraft` autosave when rebuilding missing browser history. The verifier must catch the extra operation that writes back an empty note during restore.

If a draft remains after the scenarios, the verifier reports its UUID and any matching browser case. An intermittent leftover draft has been observed. Keep the zero-draft assertion and use the recorded case and UUID to trace writes and deletion.

## Keep the check in sync

- Angular covers tabbed reactive bindings, `applyDetails`, and the outer `save`. [Contact form](../../../vaadin-form-demo/frontend/src/contact-form.ts) · [Template](../../../vaadin-form-demo/frontend/src/contact-form.html) · [ContactApi](../../../vaadin-form-demo/frontend/src/contact-api.ts)
- Vaadin covers tabbed binders, phone row lifecycle, `applyDetails`, and `saveContact`. [ContactForm](../../../vaadin-form-demo/backend/src/main/java/playground/contact/ui/ContactForm.java) · [ContactPhoneList](../../../vaadin-form-demo/backend/src/main/java/playground/contact/ui/ContactPhoneList.java)
- Both forms use [ContactHistory](../../../vaadin-form-demo/backend/src/main/frontend/contact-history.js). Angular applies [browser patches](../../../vaadin-form-demo/backend/src/main/frontend/contact-patch.js). Vaadin uses [the Java patch implementation](../../../vaadin-form-demo/backend/src/main/java/playground/contact/application/ContactPatch.java) and sends requests through [the Vaadin history bridge](../../../vaadin-form-demo/backend/src/main/frontend/vaadin-contact-history.js).
- [ContactSubmission](../../../vaadin-form-demo/backend/src/main/java/playground/contact/application/ContactSubmission.java), [ContactSchema](../../../vaadin-form-demo/backend/src/main/java/playground/contact/api/ContactSchema.java), and [ContactController](../../../vaadin-form-demo/backend/src/main/java/playground/contact/api/ContactController.java) cover the nested DTO, leaf inventory, and HTTP save entry point.
- [ContactService](../../../vaadin-form-demo/backend/src/main/java/playground/contact/application/ContactService.java), [Contact](../../../vaadin-form-demo/backend/src/main/java/playground/contact/persistence/Contact.java), and [Flyway migrations](../../../vaadin-form-demo/backend/src/main/resources/db/migration) cover validation, mapping, transaction, and stored columns.

The original sync covered subtree `1c40bc6956b7c9a196136757cff7fc19429f2f14` over `f8f00c6`. The last passing committed snapshot before Merge Patch covered commit `75a6134aff441a31f91a651636a289fd6cba427e`. The expanded check exposed the Vaadin restore regression in `3fa0923`. The latest passing run covers commit `5ba9f1a5873f4e3d8a31cc0eddd723115f23f098` and product subtree `127eb464f47f89fcb4e948f1a0797aaba9c2a174`, including draft reset and the restore fix. Use `/maintain-formal-verification-skill` when the covered paths change without a recheck.
