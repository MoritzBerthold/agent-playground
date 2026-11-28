package playground.contact.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import java.util.Optional;

public interface ContactRepository extends JpaRepository<Contact, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Contact> findLockedById(long id);
}
