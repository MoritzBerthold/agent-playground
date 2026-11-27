package playground.contact.ui;

import playground.contact.application.ContactSubmission;

final class ContactFormData {
    String fullName;
    String email;
    String notes;

    ContactSubmission toSubmission() {
        return new ContactSubmission(fullName, email, notes);
    }
}
