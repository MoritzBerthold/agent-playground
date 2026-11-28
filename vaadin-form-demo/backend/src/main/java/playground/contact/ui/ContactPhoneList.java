package playground.contact.ui;

import com.vaadin.flow.component.InputMode;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.FieldSet;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.Autocomplete;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.BeanValidationBinder;
import com.vaadin.flow.data.binder.ValidationException;
import com.vaadin.flow.data.value.ValueChangeMode;
import playground.contact.application.ContactSubmission;
import playground.contact.application.ContactSubmission.PhoneNumber;
import playground.contact.application.ContactSubmission.PhoneType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class ContactPhoneList extends VerticalLayout {
    private final List<PhoneRow> rows = new ArrayList<>();
    private final Button addPhone = new Button("Add phone", event -> addPhone());

    private final Runnable changed;

    ContactPhoneList(Runnable changed) {
        this.changed = changed;
        setPadding(false);
        add(addPhone);
    }

    private void addPhone() {
        if (rows.size() >= ContactSubmission.MAX_PHONES) return;
        var row = new PhoneRow();
        rows.add(row);
        addComponentAtIndex(rows.size() - 1, row);
        updateRows();
        changed.run();
    }

    private void updateRows() {
        for (int index = 0; index < rows.size(); index++) {
            PhoneRow row = rows.get(index);
            row.setLegendText("Phone " + (index + 1));
            row.removePhone.getElement().setAttribute("aria-label", "Remove phone " + (index + 1));
            row.moveUp.getElement().setAttribute("aria-label", "Move phone " + (index + 1) + " up");
            row.moveDown.getElement().setAttribute("aria-label", "Move phone " + (index + 1) + " down");
            row.moveUp.setEnabled(index > 0);
            row.moveDown.setEnabled(index < rows.size() - 1);
        }
        addPhone.setEnabled(rows.size() < ContactSubmission.MAX_PHONES);
    }

    private void movePhone(PhoneRow row, int offset) {
        int index = rows.indexOf(row);
        int target = index + offset;
        if (index < 0 || target < 0 || target >= rows.size()) return;
        rows.remove(index);
        rows.add(target, row);
        remove(row);
        addComponentAtIndex(target, row);
        updateRows();
        changed.run();
    }

    List<PhoneNumber> writeRecords() throws ValidationException {
        List<PhoneNumber> phones = new ArrayList<>(rows.size());
        for (PhoneRow row : rows) phones.add(row.binder.writeRecord());
        return phones;
    }

    List<PhoneNumber> readValues() {
        return rows.stream().map(row -> new PhoneNumber(row.type.getValue(), row.number.getValue())).toList();
    }

    void setValues(List<PhoneNumber> values) {
        while (rows.size() > values.size()) remove(rows.removeLast());
        while (rows.size() < values.size()) addPhone();
        for (int index = 0; index < values.size(); index++) {
            PhoneNumber value = values.get(index);
            rows.get(index).type.setValue(value.type());
            rows.get(index).number.setValue(value.number());
        }
        updateRows();
    }

    void showChanges(Map<String, String> marks) {
        for (int index = 0; index < rows.size(); index++) {
            var row = rows.get(index);
            ContactForm.showChange(row.type, marks.get("phones." + index + ".type"));
            ContactForm.showChange(row.number, marks.get("phones." + index + ".number"));
        }
    }

    void clear() {
        rows.forEach(this::remove);
        rows.clear();
        updateRows();
    }

    private final class PhoneRow extends FieldSet {
        private final BeanValidationBinder<PhoneNumber> binder = new BeanValidationBinder<>(PhoneNumber.class);
        private final Select<PhoneType> type = new Select<>();
        private final TextField number = new TextField("Phone number");
        private final Button moveUp = new Button("Move up", event -> movePhone(this, -1));
        private final Button moveDown = new Button("Move down", event -> movePhone(this, 1));
        private final Button removePhone = new Button("Remove phone", event -> {
            rows.remove(this);
            ContactPhoneList.this.remove(this);
            updateRows();
            changed.run();
        });

        PhoneRow() {
            binder.setApplyBindingsToHiddenFields(true);
            type.setLabel("Phone type");
            type.setWidthFull();
            type.setItems(PhoneType.values());
            type.setItemLabelGenerator(value -> switch (value) {
                case MOBILE -> "Mobile";
                case WORK -> "Work";
                case HOME -> "Home";
            });
            binder.bind(type, "type");
            type.setValue(PhoneType.MOBILE);

            type.addValueChangeListener(event -> { if (event.isFromClient()) changed.run(); });
            number.setWidthFull();
            number.setAutocomplete(Autocomplete.TEL);
            number.setInputMode(InputMode.TEL);
            binder.bind(number, "number");
            number.setValueChangeMode(ValueChangeMode.EAGER);
            number.addValueChangeListener(event -> { if (event.isFromClient()) changed.run(); });

            var actions = new Div(moveUp, moveDown, removePhone);
            actions.addClassName("contact-actions");
            var fields = new VerticalLayout(type, number, actions);
            fields.setPadding(false);
            setContent(fields);
        }
    }
}
