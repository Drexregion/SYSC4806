package ca.carletonu.controllers;

import ca.carletonu.models.Customer;
import ca.carletonu.models.repositories.CustomerRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Which customer the shopper is: the signed-in person, when they are a
 * customer. A seller has no cart, so for them this is empty.
 */
@Component
public class CurrentCustomer {

    private final SignedInPerson signedInPerson;
    private final CustomerRepository customerRepository;

    public CurrentCustomer(SignedInPerson signedInPerson, CustomerRepository customerRepository) {
        this.signedInPerson = signedInPerson;
        this.customerRepository = customerRepository;
    }

    /** The shopper, or empty when no customer is signed in. */
    public Optional<Customer> find() {
        // Looked up by type rather than cast: a person Hibernate already holds
        // as a lazy proxy is not an instance of Customer.
        return signedInPerson.find().flatMap(person -> customerRepository.findById(person.getId()));
    }
}
