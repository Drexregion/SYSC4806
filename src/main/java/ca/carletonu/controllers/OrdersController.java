package ca.carletonu.controllers;

import ca.carletonu.models.Transaction;
import ca.carletonu.models.repositories.TransactionRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The shopper's purchase history.
 *
 * Read only. Checkout writes one Transaction per cart line; this page reads
 * them back for the current customer and groups them by the cart they came
 * from, so one checkout reads as one order rather than as loose lines.
 */
@Controller
public class OrdersController {

    private final CurrentCustomer currentCustomer;
    private final TransactionRepository transactionRepository;

    public OrdersController(CurrentCustomer currentCustomer, TransactionRepository transactionRepository) {
        this.currentCustomer = currentCustomer;
        this.transactionRepository = transactionRepository;
    }

    @GetMapping("/orders")
    public String orders(Model model) {
        List<Transaction> purchases = currentCustomer.find()
                .map(transactionRepository::findByCustomerOrderByDateDesc)
                .orElse(List.of());
        model.addAttribute("orders", group(purchases));
        return "orders";
    }

    /**
     * Groups purchases by cart, newest order first. A row with no cart id was
     * not written by checkout, so it stands as an order of its own.
     */
    static List<PastOrder> group(List<Transaction> purchases) {
        Map<Object, List<Transaction>> byCart = new LinkedHashMap<>();
        for (Transaction purchase : purchases) {
            Object key = purchase.getCartId() != null ? purchase.getCartId() : "row-" + purchase.getId();
            byCart.computeIfAbsent(key, k -> new ArrayList<>()).add(purchase);
        }

        List<PastOrder> orders = new ArrayList<>();
        byCart.forEach((key, lines) -> {
            lines.sort(Comparator.comparing(Transaction::getId, Comparator.nullsLast(Comparator.naturalOrder())));
            Long orderId = key instanceof Long cartId ? cartId : null;
            orders.add(PastOrder.of(orderId, lines));
        });
        orders.sort(Comparator.comparing(PastOrder::date, Comparator.nullsLast(Comparator.reverseOrder())));
        return orders;
    }
}
