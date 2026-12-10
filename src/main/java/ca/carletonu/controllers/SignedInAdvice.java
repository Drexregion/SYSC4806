package ca.carletonu.controllers;

import ca.carletonu.models.Person;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Gives every page the name of whoever is signed in, for the shared header.
 * Null when nobody is.
 */
@ControllerAdvice
public class SignedInAdvice {

    private final SignedInPerson signedInPerson;

    public SignedInAdvice(SignedInPerson signedInPerson) {
        this.signedInPerson = signedInPerson;
    }

    @ModelAttribute("signedInName")
    public String signedInName() {
        return signedInPerson.find().map(Person::getName).orElse(null);
    }
}
