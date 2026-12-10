package ca.carletonu.controllers;

import ca.carletonu.models.Customer;
import ca.carletonu.models.Item;
import ca.carletonu.models.Shop;
import ca.carletonu.models.Transaction;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * How OrdersController turns a customer's Transactions into orders, without
 * HTTP or a database.
 */
class OrdersGroupingTests {

    private final Shop shop = new Shop("Lantern Works", "Lamps", "Lighting", null);
    private final Customer sam = new Customer("Sam", "sam@example.com", "pw", "555", "1 Main St");

    @Test
    void noPurchasesMeansNoOrders() {
        assertThat(OrdersController.group(List.of())).isEmpty();
    }

    @Test
    void linesFromOneCartBecomeOneOrderWithTheirTotal() {
        List<PastOrder> orders = OrdersController.group(List.of(
                purchase(2L, 7L, "Lamp", 2, 89.0, 1_000),
                purchase(1L, 7L, "Bulb", 3, 2.5, 1_000)));

        assertThat(orders).singleElement().satisfies(order -> {
            assertThat(order.orderId()).isEqualTo(7L);
            assertThat(order.lines()).extracting(Transaction::getId).containsExactly(1L, 2L);
            assertThat(order.itemCount()).isEqualTo(5);
            assertThat(order.total()).isCloseTo(185.5, within(0.001));
        });
    }

    @Test
    void ordersAreNewestFirst() {
        List<PastOrder> orders = OrdersController.group(List.of(
                purchase(1L, 7L, "Lamp", 1, 89.0, 1_000),
                purchase(2L, 8L, "Bulb", 1, 2.5, 5_000)));

        assertThat(orders).extracting(PastOrder::orderId).containsExactly(8L, 7L);
    }

    @Test
    void aRowWithNoCartStandsAsItsOwnOrder() {
        List<PastOrder> orders = OrdersController.group(List.of(
                purchase(1L, null, "Lamp", 1, 89.0, 1_000),
                purchase(2L, null, "Bulb", 1, 2.5, 1_000)));

        assertThat(orders).hasSize(2).allSatisfy(order -> assertThat(order.orderId()).isNull());
    }

    private Transaction purchase(Long id, Long cartId, String name, int quantity, double price, long time) {
        Transaction purchase = new Transaction(cartId, shop, new Item(name, name, price, 10, "Thing"), sam, quantity, price);
        ReflectionTestUtils.setField(purchase, "id", id);
        ReflectionTestUtils.setField(purchase, "date", new Date(time));
        return purchase;
    }
}
