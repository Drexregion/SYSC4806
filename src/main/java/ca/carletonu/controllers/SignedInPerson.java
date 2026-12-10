package ca.carletonu.controllers;

import ca.carletonu.models.Person;
import ca.carletonu.models.repositories.PersonRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Who is signed in, and the only class that reads or writes that in the session.
 *
 * The session holds the person's id and nothing more. The person is read from
 * the database each time, so a change to their details shows straight away and
 * an id whose person is gone counts as signed out.
 *
 * The request is Spring's proxy for whichever request is being handled, so
 * this can only be asked while handling one.
 */
@Component
public class SignedInPerson {

    private static final String PERSON_ID = "signedInPersonId";

    private final HttpServletRequest request;
    private final PersonRepository personRepository;

    public SignedInPerson(HttpServletRequest request, PersonRepository personRepository) {
        this.request = request;
        this.personRepository = personRepository;
    }

    /** The signed-in person, or empty when nobody is. Never starts a session. */
    public Optional<Person> find() {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute(PERSON_ID) instanceof Long id)) {
            return Optional.empty();
        }
        return personRepository.findById(id);
    }

    /**
     * Signs the person in. The session gets a new id, so one that was known
     * before signing in is no use afterwards.
     */
    public void signIn(Person person) {
        HttpSession session = request.getSession();
        request.changeSessionId();
        session.setAttribute(PERSON_ID, person.getId());
    }

    public void signOut() {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }
}
