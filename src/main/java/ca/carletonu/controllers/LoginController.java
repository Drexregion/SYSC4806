package ca.carletonu.controllers;

import ca.carletonu.models.Person;
import ca.carletonu.models.repositories.PersonRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Optional;

/**
 * Signing in and out.
 *
 * Passwords are compared as plain text because that is how Person stores them
 * today; hashing is out of scope for #64.
 */
@Controller
public class LoginController {

    private final SignedInPerson signedInPerson;
    private final PersonRepository personRepository;

    public LoginController(SignedInPerson signedInPerson, PersonRepository personRepository) {
        this.signedInPerson = signedInPerson;
        this.personRepository = personRepository;
    }

    /**
     * Shows the form. next is the page the visitor was sent here from, if any,
     * and is where signing in takes them.
     */
    @GetMapping("/login")
    public String form(@RequestParam(required = false) String next, Model model) {
        if (ReturnPath.isSafe(next)) {
            model.addAttribute("next", next);
            // Already signed in and still sent here: the page needs the other
            // kind of account, so asking them to sign in would make no sense.
            model.addAttribute("notice", signedInPerson.find().isPresent()
                    ? "Your account can't do that. Carts are for customers and opening a shop is for sellers."
                    : "Sign in to continue.");
        }
        return "login";
    }

    @PostMapping("/login")
    public String signIn(@RequestParam(defaultValue = "") String email,
                         @RequestParam(defaultValue = "") String password,
                         @RequestParam(required = false) String next,
                         RedirectAttributes redirectAttributes) {
        Optional<Person> person = personRepository.findFirstByEmailIgnoreCaseOrderByIdAsc(email.trim())
                .filter(found -> password.equals(found.getPassword()));

        if (person.isEmpty()) {
            // The same message either way, so it does not say which emails have accounts
            redirectAttributes.addFlashAttribute("loginError", "Wrong email or password.");
            redirectAttributes.addFlashAttribute("email", email);
            return "redirect:/login" + (ReturnPath.isSafe(next) ? "?next=" + next : "");
        }

        signedInPerson.signIn(person.get());
        return "redirect:" + (ReturnPath.isSafe(next) ? next : "/");
    }

    /** Post only, so following a link can never sign someone out. */
    @PostMapping("/logout")
    public String signOut() {
        signedInPerson.signOut();
        return "redirect:/";
    }
}
