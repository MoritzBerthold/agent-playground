package playground.contact.ui;

import com.vaadin.flow.component.ClientCallable;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.HasValue;
import com.vaadin.flow.component.HasHelper;
import com.vaadin.flow.component.InputMode;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.checkbox.CheckboxGroup;
import com.vaadin.flow.component.dependency.JsModule;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.radiobutton.RadioButtonGroup;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.component.textfield.Autocomplete;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.BeanValidationBinder;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.binder.ReadOnlyHasValue;
import com.vaadin.flow.data.binder.ValidationException;
import com.vaadin.flow.data.binder.ValidationResult;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.dom.DisabledUpdateMode;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import playground.contact.application.ContactPatch;
import playground.contact.application.ContactSubmission;
import playground.contact.application.ContactSubmission.Channel;
import playground.contact.application.ContactSubmission.ContactDetails;
import playground.contact.application.ContactSubmission.ContactWindow;
import playground.contact.application.ContactSubmission.Interest;
import playground.contact.application.ContactSubmission.MailingAddress;
import playground.contact.application.ContactSubmission.PhoneNumber;
import playground.contact.application.ContactSubmission.Preferences;
import playground.contact.application.ContactSubmission.ReferenceKind;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@JsModule("./vaadin-contact-history.js")
public class ContactForm extends VerticalLayout {
    private static final Logger logger = LoggerFactory.getLogger(ContactForm.class);

    private final BeanValidationBinder<ContactSubmission> binder = new BeanValidationBinder<>(ContactSubmission.class);
    private final BeanValidationBinder<ContactDetails> detailsBinder = new BeanValidationBinder<>(ContactDetails.class);
    private final BeanValidationBinder<MailingAddress> addressBinder = new BeanValidationBinder<>(MailingAddress.class);
    private final BeanValidationBinder<Preferences> preferencesBinder = new BeanValidationBinder<>(Preferences.class);
    private final Binder<Map<ReferenceKind, String>> referencesBinder = new Binder<>();
    private final ContactPhoneList phones = new ContactPhoneList(() -> recordChanges("You"));
    private final ReadOnlyHasValue<List<PhoneNumber>> phoneValues = new ReadOnlyHasValue<>(value -> {});
    private final ReadOnlyHasValue<Preferences> preferenceValues = new ReadOnlyHasValue<>(value -> {});
    private final ReadOnlyHasValue<Map<ReferenceKind, String>> referenceValues = new ReadOnlyHasValue<>(value -> {});
    private final TabSheet tabs = new TabSheet();
    private final Tab profileTab;
    private final Tab reachabilityTab;
    private final Tab preferencesTab;
    private final Tab referencesTab;
    private final TextField email = new TextField("Email");
    private final Dialog detailsDialog = new Dialog("Contact details");
    private final Button editDetails = new Button("Add contact details", event -> openDetails());
    private final ReadOnlyHasValue<ContactDetails> appliedDetails = new ReadOnlyHasValue<>(details ->
            editDetails.setText(details == null ? "Add contact details" : "Edit contact details"));
    private final ReadOnlyHasValue<MailingAddress> draftAddress = new ReadOnlyHasValue<>(address -> {});
    private final Paragraph detailsStatus = new Paragraph();
    private final Paragraph status = new Paragraph();
    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, Component> tracked = new LinkedHashMap<>();
    private final Map<String, String> marks = new LinkedHashMap<>();
    private final TextField fullName = new TextField("Full name");
    private final TextArea notes = new TextArea("Notes");
    private final Select<Channel> channel = new Select<>();
    private final RadioButtonGroup<ContactWindow> window = new RadioButtonGroup<>();
    private final Checkbox emailUpdates = new Checkbox("Receive email updates");
    private final DatePicker followUp = new DatePicker("Follow-up date");
    private final IntegerField priority = new IntegerField("Priority (1–5)");
    private final CheckboxGroup<Interest> interests = new CheckboxGroup<>();
    private final Map<ReferenceKind, TextField> referenceInputs = new EnumMap<>(ReferenceKind.class);
    private final Paragraph draftStatus = new Paragraph();
    private final Paragraph chatReply = new Paragraph();
    private final Select<String> chatField = new Select<>();
    private final TextField chatInput = new TextField("Simulated AI chat");
    private final Button save = new Button("Save contact", event -> saveContact());
    private final VerticalLayout chat;
    private final Button undo = new Button("Undo change", event ->
            getElement().executeJs("window.vaadinContactHistory.step(this, 'undo')"));
    private final Button redo = new Button("Redo change", event ->
            getElement().executeJs("window.vaadinContactHistory.step(this, 'redo')"));
    private UUID draftId = UUID.randomUUID();
    private JsonNode draftBase;
    private JsonNode baseline;
    private JsonNode current;
    private int undoCount;
    private int redoCount;
    private boolean applying;
    private boolean waitingForDraft = true;
    private boolean saving;
    private boolean resetting;

    public ContactForm(Validator validator) {
        setPadding(false);
        binder.setApplyBindingsToHiddenFields(true);
        preferencesBinder.setApplyBindingsToHiddenFields(true);
        referencesBinder.setApplyBindingsToHiddenFields(true);

        fullName.setWidthFull();
        fullName.setAutocomplete(Autocomplete.NAME);
        binder.bind(fullName, "fullName");
        fullName.setValueChangeMode(ValueChangeMode.EAGER);
        track("fullName", fullName);

        email.setWidthFull();
        email.setAutocomplete(Autocomplete.EMAIL);
        email.setInputMode(InputMode.EMAIL);
        binder.bind(email, "email");
        email.setValueChangeMode(ValueChangeMode.EAGER);
        track("email", email);

        notes.setWidthFull();
        binder.bind(notes, "notes");
        notes.setValueChangeMode(ValueChangeMode.EAGER);
        track("notes", notes);
        binder.bind(appliedDetails, "details");
        binder.bind(phoneValues, "phones");
        binder.bind(preferenceValues, "preferences");
        binder.bind(referenceValues, "references");

        editDetails.getElement().setAttribute("aria-haspopup", "dialog");
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        status.getElement().setAttribute("role", "status");
        status.addClassName("contact-status");
        configureDetailsDialog();
        tabs.setWidthFull();
        profileTab = tabs.add("Profile", tabContent(fullName, notes, editDetails));
        reachabilityTab = tabs.add("Reachability", tabContent(email, phones));
        preferencesTab = tabs.add("Preferences", configurePreferences());
        referencesTab = tabs.add("References", tabContent(
                bindReference("CRM ID", ReferenceKind.CRM_ID, validator),
                bindReference("Member ID", ReferenceKind.MEMBER_ID, validator)));
        resetPreferences();
        baseline = json.valueToTree(readValues());
        current = baseline;
        draftBase = current;
        updateHistoryButtons();
        draftStatus.getElement().setAttribute("role", "status");
        draftStatus.addClassName("contact-status");
        chatField.setLabel("Field to update");
        chatField.setWidthFull();
        chatField.setItems("notes", "fullName", "email");
        chatField.setItemLabelGenerator(field -> switch (field) {
            case "fullName" -> "Full name";
            case "email" -> "Email";
            default -> "Notes";
        });
        chatField.setValue("notes");
        chatInput.setMaxLength(2000);
        chatInput.setWidthFull();
        chatReply.getElement().setAttribute("role", "status");
        chat = tabContent(chatField, chatInput, new Button("Send to AI chat", event -> {
            String message = chatInput.getValue().strip();
            if (message.isEmpty()) return;
            ArrayNode patch = json.createArrayNode();
            patch.addObject().put("op", "replace").put("path", "/" + chatField.getValue()).put("value", message);
            applyPatch(patch);
            recordChanges("AI chat");
            chatReply.setText("AI patch: " + patch);
            chatInput.clear();
        }), chatReply);
        chat.getElement().setAttribute("data-contact-chat", "");
        var actions = new Div(undo, redo, new Button("Reset draft", event -> resetDraft()), save);
        actions.addClassName("contact-actions");
        add(tabs, actions, status, draftStatus, chat, detailsDialog);
        setEnabled(false);
        getElement().executeJs("window.vaadinContactHistory.initialize(this)");
    }

    private <C extends Component & HasValue<?, ?>> void track(String path, C field) {
        tracked.put(path, field);
        field.addValueChangeListener(event -> {
            if (event.isFromClient()) recordChanges("You");
        });
    }

    static void showChange(Component field, String source) {
        String description = source == null ? null : "Changed by " + source;
        if (field instanceof HasHelper helper) helper.setHelperText(description);
        if (source == null) {
            field.getElement().removeAttribute("aria-description");
            field.getElement().removeAttribute("data-change-source");
            return;
        }
        field.getElement().setAttribute("aria-description", description);
        field.getElement().setAttribute("data-change-source", source);
    }

    private void renderMarks() {
        tracked.forEach((path, field) -> showChange(field, marks.get(path)));
        phones.showChanges(marks);
    }

    private ContactSubmission readValues() {
        Map<ReferenceKind, String> references = new EnumMap<>(ReferenceKind.class);
        referenceInputs.forEach((kind, input) -> references.put(kind, input.getValue()));
        var preferences = new Preferences(channel.getValue(), window.getValue(), emailUpdates.getValue(),
                followUp.getValue(), priority.getValue(), interests.getValue().stream().sorted().toList());
        return new ContactSubmission(fullName.getValue(), email.getValue(), notes.getValue(), appliedDetails.getValue(),
                phones.readValues(), preferences, references);
    }

    private void applyPatch(JsonNode patch) {
        writeSubmission(ContactPatch.apply((ObjectNode) current, patch));
    }

    private void writeSubmission(ObjectNode result) {
        ContactSubmission values = json.treeToValue(result, ContactSubmission.class);
        if (values.fullName() == null || values.email() == null || values.notes() == null ||
                values.phones() == null || values.phones().size() > ContactSubmission.MAX_PHONES ||
                values.preferences() == null || values.references() == null) {
            throw new IllegalArgumentException("Incomplete contact patch");
        }
        applying = true;
        try {
            fullName.setValue(values.fullName());
            email.setValue(values.email());
            notes.setValue(values.notes());
            appliedDetails.setValue(values.details());
            phones.setValues(values.phones());
            preferencesBinder.readRecord(values.preferences());
            referencesBinder.readBean(values.references());
        } finally {
            applying = false;
        }
    }

    private void recordChanges(String source) {
        recordChanges(source, true);
    }

    private void recordChanges(String source, boolean saveDraft) {
        if (applying || current == null) return;
        JsonNode next = json.valueToTree(readValues());
        if (next.equals(current)) return;
        var previous = historyChange(ContactPatch.diff(next, current), json.valueToTree(marks));
        refreshMarks(source, next);
        var forward = historyChange(ContactPatch.diff(current, next), json.valueToTree(marks));
        getElement().executeJs("window.vaadinContactHistory.record(this, $0, $1)",
                previous.toString(), forward.toString());
        undoCount++;
        redoCount = 0;
        updateHistoryButtons();
        current = next;
        if (saveDraft) autosave();
    }

    private void refreshMarks(String source, JsonNode next) {
        tracked.keySet().forEach(path -> markField(source, next, path));
        for (int index = 0; index < ContactSubmission.MAX_PHONES; index++) {
            markField(source, next, "phones." + index + ".type");
            markField(source, next, "phones." + index + ".number");
        }
        renderMarks();
    }

    private void markField(String source, JsonNode next, String path) {
        String pointer = "/" + path.replace('.', '/');
        JsonNode value = next.at(pointer);
        if (value.isMissingNode() || value.equals(baseline.at(pointer))) marks.remove(path);
        else if (!value.equals(current.at(pointer))) marks.put(path, source);
    }

    @ClientCallable(DisabledUpdateMode.ALWAYS)
    public void restoreDraft(String id, String document, String journal) {
        if (!waitingForDraft) return;
        waitingForDraft = false;
        try {
            draftId = UUID.fromString(id);
            if (document.isEmpty()) throw new IllegalStateException("Draft request failed");
            JsonNode patch = json.readTree(document);
            if (!patch.isNull()) {
                var stored = ContactPatch.applyDraft((ObjectNode) baseline, patch);
                writeSubmission(ContactPatch.apply((ObjectNode) baseline, stored));
                draftBase = stored;
                if (!restoreHistory(journal)) recordChanges("You", false);
                draftStatus.setText("Draft restored.");
            }
            setEnabled(true);
        } catch (RuntimeException exception) {
            logger.warn("Could not restore the contact draft", exception);
            setEnabled(true);
            tabs.getElement().setEnabled(false);
            chat.setEnabled(false);
            save.setEnabled(false);
            undo.setEnabled(false);
            redo.setEnabled(false);
            draftStatus.setText("Could not restore the draft. Reload to retry or reset it.");
        }
    }

    private boolean restoreHistory(String journal) {
        if (journal.isEmpty()) return false;
        try {
            JsonNode history = json.readTree(journal);
            ObjectNode restored = json.valueToTree(readValues());
            if (!draftId.toString().equals(history.path("id").asString()) ||
                    !restored.toString().equals(history.path("snapshot").asString())) {
                return false;
            }
            JsonNode restoredMarks = history.path("marks");
            var undoEntries = restoreStack(history.path("changes"), restored, restoredMarks, "undo", "redo");
            var redoEntries = restoreStack(history.has("redo") ? history.path("redo") : json.createArrayNode(),
                    restored, restoredMarks, "redo", "undo");
            current = restored;
            readMarks(restoredMarks);
            renderMarks();
            undoCount = undoEntries.size();
            redoCount = redoEntries.size();
            updateHistoryButtons();
            getElement().executeJs("window.vaadinContactHistory.restore(this, $0, $1)",
                    undoEntries.toString(), redoEntries.toString());
            return true;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private ArrayNode restoreStack(JsonNode entries, ObjectNode snapshot, JsonNode snapshotMarks,
                                   String direction, String opposite) {
        if (!entries.isArray()) throw new IllegalArgumentException("Invalid contact history");
        var stack = new ArrayList<ObjectNode>(entries.size());
        for (int index = entries.size() - 1; index >= 0; index--) {
            JsonNode entry = entries.get(index);
            JsonNode patch = json.readTree(entry.path("patch").asString());
            JsonNode previousMarks = json.readTree(entry.path("marks").asString());
            if ((!patch.isObject() && !patch.isArray()) || !previousMarks.isObject()) {
                throw new IllegalArgumentException("Invalid contact history entry");
            }
            ObjectNode previous = ContactPatch.apply(snapshot, patch);
            stack.add(json.createObjectNode()
                    .set(direction, entry)
                    .set(opposite, historyChange(ContactPatch.diff(previous, snapshot), snapshotMarks)));
            snapshot = previous;
            snapshotMarks = previousMarks;
        }
        return json.valueToTree(stack.reversed());
    }

    private ObjectNode historyChange(JsonNode patch, JsonNode changeMarks) {
        return json.createObjectNode().put("patch", patch.toString()).put("marks", changeMarks.toString());
    }

    private void updateHistoryButtons() {
        undo.setEnabled(undoCount > 0);
        redo.setEnabled(redoCount > 0);
    }

    @ClientCallable
    public void applyHistory(String direction, String patch, String changeMarks) {
        boolean redoing = "redo".equals(direction);
        if (redoing ? redoCount == 0 : !"undo".equals(direction) || undoCount == 0) return;
        try {
            JsonNode change = json.readTree(patch);
            JsonNode restoredMarks = json.readTree(changeMarks);
            if ((!change.isObject() && !change.isArray()) || !restoredMarks.isObject()) {
                throw new IllegalArgumentException("Invalid contact history entry");
            }
            applyPatch(change);
            current = json.valueToTree(readValues());
            readMarks(restoredMarks);
            renderMarks();
            undoCount += redoing ? 1 : -1;
            redoCount += redoing ? -1 : 1;
            updateHistoryButtons();
            autosave();
        } catch (RuntimeException exception) {
            logger.warn("Could not apply contact edit history", exception);
            undoCount = 0;
            redoCount = 0;
            updateHistoryButtons();
            getElement().executeJs("window.vaadinContactHistory.restore(this, '[]', '[]')");
            draftStatus.setText("Could not " + direction + " the last change.");
        }
    }

    private void readMarks(JsonNode values) {
        marks.clear();
        values.properties().forEach(entry -> {
            String source = entry.getValue().asString();
            if ("You".equals(source) || "AI chat".equals(source)) marks.put(entry.getKey(), source);
        });
    }

    private void autosave() {
        var patch = ContactPatch.diff(draftBase, current);
        draftBase = current;
        getElement().executeJs("window.vaadinContactHistory.save(this, $0, $1, $2, $3)",
                patch.toString(), current.toString(), json.writeValueAsString(marks), draftStatus.getElement());
    }

    private static VerticalLayout tabContent(Component... fields) {
        var panel = new VerticalLayout(fields);
        panel.setPadding(false);
        return panel;
    }

    private VerticalLayout configurePreferences() {
        channel.setLabel("Preferred channel");
        channel.setWidthFull();
        channel.setItems(Channel.values());
        channel.setItemLabelGenerator(value -> switch (value) {
            case EMAIL -> "Email";
            case PHONE -> "Phone";
            case MAIL -> "Mail";
        });
        preferencesBinder.bind(channel, "preferredChannel");

        window.setLabel("Best time to contact");
        window.setItems(ContactWindow.values());
        window.setItemLabelGenerator(value -> switch (value) {
            case ANYTIME -> "Any time";
            case MORNING -> "Morning";
            case EVENING -> "Evening";
        });
        preferencesBinder.bind(window, "contactWindow");

        preferencesBinder.bind(emailUpdates, "emailUpdates");

        followUp.setWidthFull();
        followUp.setI18n(new DatePicker.DatePickerI18n().setDateFormat("yyyy-MM-dd"));
        preferencesBinder.bind(followUp, "followUpDate");

        priority.setWidthFull();
        priority.setStepButtonsVisible(true);
        preferencesBinder.bind(priority, "priority");

        interests.setLabel("Interests");
        interests.setItems(Interest.values());
        interests.setItemLabelGenerator(value -> switch (value) {
            case NEWS -> "News";
            case EVENTS -> "Events";
            case PRODUCT_UPDATES -> "Product updates";
        });
        preferencesBinder.forField(interests)
                .withConverter(selected -> selected.stream().sorted().toList(),
                        values -> values == null ? Set.of() : Set.copyOf(values))
                .bind("interests");

        track("preferences.preferredChannel", channel);
        track("preferences.contactWindow", window);
        track("preferences.emailUpdates", emailUpdates);
        track("preferences.followUpDate", followUp);
        track("preferences.priority", priority);
        track("preferences.interests", interests);
        return tabContent(channel, window, emailUpdates, followUp, priority, interests);
    }

    private TextField bindReference(String label, ReferenceKind kind, Validator validator) {
        TextField field = new TextField(label);
        field.setWidthFull();
        referencesBinder.forField(field)
                .withValidator((value, context) -> {
                    Map<ReferenceKind, String> entry = value.isBlank() ? Map.of() : Map.of(kind, value);
                    return validator.validateValue(ContactSubmission.class, "references", entry).stream()
                            .findFirst().map(violation -> ValidationResult.error(violation.getMessage()))
                            .orElseGet(ValidationResult::ok);
                })
                .bind(map -> map.getOrDefault(kind, ""), (map, value) -> {
                    if (value.isBlank()) map.remove(kind);
                    else map.put(kind, value);
                });
        field.setValueChangeMode(ValueChangeMode.EAGER);
        referenceInputs.put(kind, field);
        track("references." + kind.name(), field);
        return field;
    }

    private void resetPreferences() {
        preferencesBinder.readRecord(new Preferences(Channel.EMAIL, ContactWindow.ANYTIME, false, null, null, List.of()));
    }

    private void configureDetailsDialog() {
        TextField organization = new TextField("Organization");
        organization.setAutocomplete(Autocomplete.ORGANIZATION);
        // The address value is assembled by its own binder and has no required indicator.
        detailsBinder.setRequiredConfigurator(null);
        detailsBinder.bind(organization, "organization");
        detailsBinder.bind(draftAddress, "mailingAddress");

        TextField street = new TextField("Street address");
        street.setAutocomplete(Autocomplete.ADDRESS_LINE1);
        addressBinder.bind(street, "street");

        TextField city = new TextField("City");
        city.setAutocomplete(Autocomplete.ADDRESS_LEVEL2);
        addressBinder.bind(city, "city");

        TextField postalCode = new TextField("Postal code");
        postalCode.setAutocomplete(Autocomplete.POSTAL_CODE);
        addressBinder.bind(postalCode, "postalCode");
        tracked.put("details.organization", organization);
        tracked.put("details.mailingAddress.street", street);
        tracked.put("details.mailingAddress.city", city);
        tracked.put("details.mailingAddress.postalCode", postalCode);

        VerticalLayout fields = new VerticalLayout(organization, street, city, postalCode, detailsStatus);
        fields.setPadding(false);
        fields.setAlignItems(Alignment.STRETCH);
        detailsStatus.getElement().setAttribute("role", "alert");
        detailsStatus.getStyle().set("margin", "0");
        detailsDialog.add(fields);
        detailsDialog.setHeaderTitle("Contact details");
        detailsDialog.setCloseOnOutsideClick(false);
        Button cancel = new Button("Cancel", event -> detailsDialog.close());
        Button apply = new Button("Apply changes", event -> applyDetails());
        apply.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        detailsDialog.getFooter().add(cancel, apply);
    }

    private void openDetails() {
        ContactDetails details = appliedDetails.getValue();
        detailsBinder.readRecord(details);
        addressBinder.readRecord(details == null ? null : details.mailingAddress());
        detailsStatus.setText("");
        detailsDialog.open();
    }

    private void applyDetails() {
        detailsStatus.setText("");
        try {
            draftAddress.setValue(addressBinder.writeRecord());
            appliedDetails.setValue(detailsBinder.writeRecord());
        } catch (ValidationException exception) {
            detailsBinder.validate();
            detailsStatus.setText("Check the highlighted fields and try again.");
            return;
        }
        detailsDialog.close();
        recordChanges("You");
    }

    private void saveContact() {
        if (saving || resetting || detailsDialog.isOpened()) {
            return;
        }
        status.setText("");
        ContactSubmission submission;
        Tab invalidTab = reachabilityTab;
        try {
            phoneValues.setValue(phones.writeRecords());
            invalidTab = preferencesTab;
            preferenceValues.setValue(preferencesBinder.writeRecord());
            invalidTab = referencesTab;
            Map<ReferenceKind, String> references = new EnumMap<>(ReferenceKind.class);
            referencesBinder.writeBean(references);
            referenceValues.setValue(references);
            invalidTab = profileTab;
            submission = binder.writeRecord();
        } catch (ValidationException exception) {
            if (invalidTab == profileTab && exception.getFieldValidationErrors().stream().allMatch(error -> error.getField() == email)) {
                invalidTab = reachabilityTab;
            }
            tabs.setSelectedTab(invalidTab);
            status.setText("Check the highlighted fields and try again.");
            return;
        }
        saving = true;
        setEnabled(false);
        getElement().executeJs("window.vaadinContactHistory.submit(this, $0)", json.writeValueAsString(submission));
    }

    @ClientCallable(DisabledUpdateMode.ALWAYS)
    public void finishSave(String id) {
        if (!saving) return;
        saving = false;
        setEnabled(true);
        if (!id.matches("[1-9][0-9]{0,15}")) {
            status.setText("Could not save the contact. Please try again.");
            return;
        }
        clearDraft();
        status.setText("Saved contact #" + id + ".");
    }

    private void resetDraft() {
        if (saving || resetting || detailsDialog.isOpened()) return;
        resetting = true;
        setEnabled(false);
        getElement().executeJs("window.vaadinContactHistory.discard(this)");
    }

    @ClientCallable(DisabledUpdateMode.ALWAYS)
    public void finishReset(String result) {
        if (!resetting) return;
        resetting = false;
        setEnabled(true);
        if ("cancelled".equals(result)) return;
        if (!"discarded".equals(result)) {
            status.setText("Could not reset the draft. Please try again.");
            return;
        }
        clearDraft();
        status.setText("Draft reset.");
    }

    private void clearDraft() {
        tabs.getElement().setEnabled(true);
        chat.setEnabled(true);
        save.setEnabled(true);
        binder.readRecord(null);
        phones.clear();
        resetPreferences();
        referencesBinder.readBean(null);
        detailsBinder.readRecord(null);
        addressBinder.readRecord(null);
        detailsStatus.setText("");
        chatInput.clear();
        chatField.setValue("notes");
        tabs.setSelectedTab(profileTab);
        draftId = UUID.randomUUID();
        current = json.valueToTree(readValues());
        baseline = current;
        draftBase = current;
        marks.clear();
        renderMarks();
        undoCount = 0;
        redoCount = 0;
        updateHistoryButtons();
        draftStatus.setText("");
        chatReply.setText("");
        getElement().executeJs("window.vaadinContactHistory.reset(this, $0)", draftId.toString());
    }
}
