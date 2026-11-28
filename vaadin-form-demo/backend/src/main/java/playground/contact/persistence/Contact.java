package playground.contact.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import playground.contact.application.ContactSubmission;
import playground.contact.application.ContactSubmission.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Entity
@Table(name = "contacts")
public class Contact {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(length = 2000)
    private String notes;

    @Embedded
    private Details details;

    @Embedded
    private Preferences preferences;

    @ElementCollection
    @CollectionTable(name = "contact_phones", joinColumns = @JoinColumn(name = "contact_id"))
    @OrderColumn(name = "position")
    private List<Phone> phones;

    @ElementCollection
    @CollectionTable(name = "contact_interests", joinColumns = @JoinColumn(name = "contact_id"))
    @OrderColumn(name = "position")
    @Column(name = "interest", nullable = false, length = 20)
    private List<String> interests;

    @ElementCollection
    @CollectionTable(name = "contact_references", joinColumns = @JoinColumn(name = "contact_id"))
    @MapKeyColumn(name = "reference_kind", length = 20)
    @Column(name = "reference_value", nullable = false, length = 80)
    private Map<String, String> references;

    protected Contact() {
    }

    public Contact(String fullName, String email, String notes, Details details, Preferences preferences,
                   List<Phone> phones, List<String> interests, Map<String, String> references) {
        this.fullName = fullName;
        this.email = email;
        this.notes = notes;
        this.details = details;
        this.preferences = preferences;
        this.phones = phones;
        this.interests = interests;
        this.references = references;
    }

    public Long getId() {
        return id;
    }

    public void updateFrom(Contact updated) {
        fullName = updated.fullName;
        email = updated.email;
        notes = updated.notes;
        details = updated.details;
        preferences = updated.preferences;
        phones.clear();
        phones.addAll(updated.phones);
        interests.clear();
        interests.addAll(updated.interests);
        references.clear();
        references.putAll(updated.references);
    }

    public ContactSubmission submission() {
        var contactDetails = details == null ? null : new ContactDetails(details.organization(),
                new MailingAddress(details.street(), details.city(), details.postalCode()));
        var contactPreferences = preferences == null ? null : new ContactSubmission.Preferences(
                Channel.valueOf(preferences.preferredChannel()), ContactWindow.valueOf(preferences.contactWindow()),
                preferences.emailUpdates(), preferences.followUpDate(), preferences.priority(),
                interests.stream().map(Interest::valueOf).toList());
        return new ContactSubmission(fullName, email, notes, contactDetails,
                phones.stream().map(phone -> new PhoneNumber(PhoneType.valueOf(phone.type()), phone.number())).toList(),
                contactPreferences, references.entrySet().stream().collect(Collectors.toMap(
                        entry -> ReferenceKind.valueOf(entry.getKey()), Map.Entry::getValue)));
    }

    @Embeddable
    public record Details(
            @Column(length = 120) String organization,
            @Column(name = "mailing_street", length = 160) String street,
            @Column(name = "mailing_city", length = 100) String city,
            @Column(name = "mailing_postal_code", length = 20) String postalCode
    ) {
    }

    @Embeddable
    public record Preferences(
            @Column(name = "preferred_channel", length = 10) String preferredChannel,
            @Column(name = "contact_window", length = 10) String contactWindow,
            @Column(name = "email_updates") Boolean emailUpdates,
            @Column(name = "follow_up_date") LocalDate followUpDate,
            @Column(name = "contact_priority") Integer priority
    ) {
    }

    @Embeddable
    public record Phone(
            @Column(name = "phone_type", nullable = false, length = 10) String type,
            @Column(name = "phone_number", nullable = false, length = 24) String number
    ) {
    }
}
