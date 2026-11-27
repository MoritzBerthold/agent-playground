package playground.contact.ui;

import com.vaadin.flow.component.WebComponentExporter;
import com.vaadin.flow.component.webcomponent.WebComponent;

public class ContactFormExporter extends WebComponentExporter<ContactForm> {
    public ContactFormExporter() {
        super("contact-form");
    }

    @Override
    protected void configureInstance(WebComponent<ContactForm> webComponent, ContactForm form) {
    }
}
