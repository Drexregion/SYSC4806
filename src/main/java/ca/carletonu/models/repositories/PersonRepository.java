package ca.carletonu.models.repositories;

import ca.carletonu.models.Person;
import org.springframework.data.repository.CrudRepository;

import java.util.Optional;

public interface PersonRepository extends CrudRepository<Person, Long> {

    /**
     * The person who signs in with this email. Nothing makes emails unique yet,
     * so the oldest account wins.
     */
    Optional<Person> findFirstByEmailIgnoreCaseOrderByIdAsc(String email);

}
