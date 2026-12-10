package ca.carletonu.controllers;

import ca.carletonu.cqrs.commands.UpdateAccountCommand;
import ca.carletonu.cqrs.handlers.UpdateAccountCommandHandler;
import ca.carletonu.models.Person;
import ca.carletonu.models.Seller;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Optional;

/**
 * The signed-in person's own account.
 *
 * There is no id in the URL: the account is always that of whoever is signed
 * in, so nobody can open or edit someone else's by changing the address.
 */
@Controller
public class AccountController {

    private final SignedInPerson signedInPerson;
    private final CurrentSeller currentSeller;
    private final UpdateAccountCommandHandler updateAccountCommandHandler;

    public AccountController(SignedInPerson signedInPerson,
                             CurrentSeller currentSeller,
                             UpdateAccountCommandHandler updateAccountCommandHandler) {
        this.signedInPerson = signedInPerson;
        this.currentSeller = currentSeller;
        this.updateAccountCommandHandler = updateAccountCommandHandler;
    }

    @GetMapping("/account")
    public String account(Model model) {
        model.addAttribute("person", person());

        // Only a seller has shops, so for a customer the page leaves them out
        Optional<Seller> seller = currentSeller.find();
        model.addAttribute("isSeller", seller.isPresent());
        seller.ifPresent(found -> model.addAttribute("shops", found.getShops()));
        return "account";
    }

    /**
     * Saves a new name and phone. Those are the only fields read, so a request
     * made by hand cannot change the email or password.
     */
    @PostMapping("/account")
    public String update(@RequestParam(defaultValue = "") String name,
                         @RequestParam(defaultValue = "") String phone,
                         RedirectAttributes redirectAttributes) {
        try {
            updateAccountCommandHandler.handle(new UpdateAccountCommand(person().getId(), name, phone));
            redirectAttributes.addFlashAttribute("accountMessage", "Your details were saved.");
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("accountError", e.getMessage());
            // What was typed, so it can be corrected rather than typed again
            redirectAttributes.addFlashAttribute("typedName", name);
            redirectAttributes.addFlashAttribute("typedPhone", phone);
        }
        return "redirect:/account";
    }

    /** SignInInterceptor has already sent anyone signed out to the sign-in page. */
    private Person person() {
        return signedInPerson.find()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Nobody is signed in"));
    }
}
