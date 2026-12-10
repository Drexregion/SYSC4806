package ca.carletonu.controllers;

import ca.carletonu.models.Seller;
import ca.carletonu.models.repositories.SellerRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Which seller the merchant is: the signed-in person, when they are a seller.
 */
@Component
public class CurrentSeller {

    private final SignedInPerson signedInPerson;
    private final SellerRepository sellerRepository;

    public CurrentSeller(SignedInPerson signedInPerson, SellerRepository sellerRepository) {
        this.signedInPerson = signedInPerson;
        this.sellerRepository = sellerRepository;
    }

    /** The merchant, or empty when no seller is signed in. */
    public Optional<Seller> find() {
        return signedInPerson.find().flatMap(person -> sellerRepository.findById(person.getId()));
    }
}
