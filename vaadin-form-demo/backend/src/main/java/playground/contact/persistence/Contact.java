package playground.contact.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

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

    protected Contact() {
    }

    public Contact(String fullName, String email, String notes) {
        this.fullName = fullName;
        this.email = email;
        this.notes = notes;
    }

    public Long getId() {
        return id;
    }
}
