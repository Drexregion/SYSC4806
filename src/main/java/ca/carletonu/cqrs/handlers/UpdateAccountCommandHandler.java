package ca.carletonu.cqrs.handlers;

import ca.carletonu.cqrs.commands.UpdateAccountCommand;
import ca.carletonu.models.Person;
import ca.carletonu.models.repositories.PersonRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles the command to change a person's name and phone.
 *
 * No event is published: no read model keeps a person's details, so nothing
 * would listen for one.
 */
@Service
public class UpdateAccountCommandHandler {

    /** Both fields are stored in a VARCHAR(255) column. */
    static final int MAX_LENGTH = 255;

    private final PersonRepository personRepository;

    public UpdateAccountCommandHandler(PersonRepository personRepository) {
        this.personRepository = personRepository;
    }

    /**
     * @throws IllegalArgumentException if the change is refused; the message says why
     */
    @Transactional
    public Person handle(UpdateAccountCommand command) {
        String name = command.name() == null ? "" : command.name().trim();
        String phone = command.phone() == null ? "" : command.phone().trim();

        if (name.isEmpty()) {
            throw new IllegalArgumentException("Name is required.");
        }
        if (name.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Name has to be " + MAX_LENGTH + " characters or fewer.");
        }
        if (phone.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Phone has to be " + MAX_LENGTH + " characters or fewer.");
        }
        if (command.personId() == null) {
            throw new IllegalArgumentException("There is no account to change.");
        }

        Person person = personRepository.findById(command.personId())
                .orElseThrow(() -> new IllegalArgumentException("There is no account to change."));
        person.setName(name);
        person.setPhone(phone.isEmpty() ? null : phone);
        return personRepository.save(person);
    }
}
