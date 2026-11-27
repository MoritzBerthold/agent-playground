package playground.contact.ui;

import com.vaadin.flow.component.InputMode;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.Autocomplete;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.validator.BeanValidator;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.metadata.BeanDescriptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import playground.contact.application.ContactService;
import playground.contact.application.ContactSubmission;

public class ContactForm extends VerticalLayout {
    private static final Logger logger = LoggerFactory.getLogger(ContactForm.class);

    private final Binder<ContactFormData> binder = new Binder<>();
    private final Paragraph status = new Paragraph();
    private final ContactService contacts;

    public ContactForm(ContactService contacts, Validator validator) {
        this.contacts = contacts;
        BeanDescriptor rules = validator.getConstraintsForClass(ContactSubmission.class);
        setPadding(false);

        TextField fullName = new TextField("Full name");
        fullName.setWidthFull();
        fullName.setAutocomplete(Autocomplete.NAME);
        fullName.setRequiredIndicatorVisible(isRequired(rules, "fullName"));
        binder.forField(fullName)
                .withValidator(new BeanValidator(ContactSubmission.class, "fullName"))
                .bind(data -> data.fullName, (data, value) -> data.fullName = value);

        TextField email = new TextField("Email");
        email.setWidthFull();
        email.setAutocomplete(Autocomplete.EMAIL);
        email.setInputMode(InputMode.EMAIL);
        email.setRequiredIndicatorVisible(isRequired(rules, "email"));
        binder.forField(email)
                .withValidator(new BeanValidator(ContactSubmission.class, "email"))
                .bind(data -> data.email, (data, value) -> data.email = value);

        TextArea notes = new TextArea("Notes");
        notes.setWidthFull();
        notes.setRequiredIndicatorVisible(isRequired(rules, "notes"));
        binder.forField(notes)
                .withValidator(new BeanValidator(ContactSubmission.class, "notes"))
                .bind(data -> data.notes, (data, value) -> data.notes = value);

        Button save = new Button("Save contact", event -> saveContact());
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        status.getElement().setAttribute("role", "status");
        status.getStyle().set("margin", "0");
        add(fullName, email, notes, save, status);
    }

    private static boolean isRequired(BeanDescriptor rules, String property) {
        var constraints = rules.getConstraintsForProperty(property);
        return constraints != null && constraints.getConstraintDescriptors().stream()
                .anyMatch(rule -> rule.getAnnotation() instanceof NotBlank);
    }

    private void saveContact() {
        status.setText("");
        ContactFormData data = new ContactFormData();
        if (!binder.writeBeanIfValid(data)) {
            status.setText("Check the highlighted fields and try again.");
            return;
        }

        long id;
        try {
            id = contacts.save(data.toSubmission());
        } catch (ConstraintViolationException exception) {
            status.setText("Check the contact details and try again.");
            return;
        } catch (DataAccessException | TransactionException exception) {
            logger.error("Could not save contact", exception);
            status.setText("Could not save the contact. Please try again.");
            return;
        }

        binder.readBean(null);
        status.setText("Saved contact #" + id + ".");
    }
}
