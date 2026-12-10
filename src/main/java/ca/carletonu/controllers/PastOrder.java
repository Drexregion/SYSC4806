package ca.carletonu.controllers;

import ca.carletonu.models.Transaction;

import java.util.Date;
import java.util.List;

/**
 * One checkout as the purchase history page shows it: the Transactions it
 * wrote, read back together.
 *
 * @param orderId the checked-out cart's id, or null for a row checkout did not write
 * @param date    when the order was placed
 * @param lines   one Transaction per product bought, in the order checkout wrote them
 * @param total   the sum of the lines, at the prices paid
 */
public record PastOrder(Long orderId, Date date, List<Transaction> lines, double total) {

    static PastOrder of(Long orderId, List<Transaction> lines) {
        Date placed = lines.stream()
                .map(Transaction::getDate)
                .filter(date -> date != null)
                .max(Date::compareTo)
                .orElse(null);
        double total = lines.stream().mapToDouble(Transaction::getSubtotal).sum();
        return new PastOrder(orderId, placed, List.copyOf(lines), total);
    }

    public int itemCount() {
        return lines.stream().mapToInt(line -> line.getQuantity() == null ? 0 : line.getQuantity()).sum();
    }
}
