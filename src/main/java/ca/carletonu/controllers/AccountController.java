package ca.carletonu.controllers;

import ca.carletonu.cqrs.commands.UpdateAccountCommand;
import ca.carletonu.cqrs.handlers.UpdateAccountCommandHandler;
import ca.carletonu.models.Person;
import ca.carletonu.models.Seller;
import ca.carletonu.models.repositories.TransactionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Optional;

/**
 * The signed-in person's own account.
 *
 * There is no id in the URL: the account is always that of whoever is signed
 * in, so nobody can open or edit someone else's by changing the address.
 */
@Controller
public class AccountController {

    /** How many orders the page lists. The orders page has all of them. */
    private static final int RECENT_ORDER_COUNT = 3;

    private final SignedInPerson signedInPerson;
    private final CurrentSeller currentSeller;
    private final CurrentCustomer currentCustomer;
    private final TransactionRepository transactionRepository;
    private final UpdateAccountCommandHandler updateAccountCommandHandler;

    public AccountController(SignedInPerson signedInPerson,
                             CurrentSeller currentSeller,
                             CurrentCustomer currentCustomer,
                             TransactionRepository transactionRepository,
                             UpdateAccountCommandHandler updateAccountCommandHandler) {
        this.signedInPerson = signedInPerson;
        this.currentSeller = currentSeller;
        this.currentCustomer = currentCustomer;
        this.transactionRepository = transactionRepository;
        this.updateAccountCommandHandler = updateAccountCommandHandler;
    }

    @GetMapping("/account")
    public String account(Model model) {
        model.addAttribute("person", person());

        // Only a seller has shops and only a customer has orders, so the page
        // leaves out whichever does not apply.
        Optional<Seller> seller = currentSeller.find();
        model.addAttribute("isSeller", seller.isPresent());
        seller.ifPresent(found -> model.addAttribute("shops", found.getShops()));
        currentCustomer.find().ifPresent(customer -> {
            // Grouped the same way as on the orders page, newest first
            List<PastOrder> orders = OrdersController.group(
                    transactionRepository.findByCustomerOrderByDateDesc(customer));
            model.addAttribute("recentOrders", orders.stream().limit(RECENT_ORDER_COUNT).toList());
        });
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
