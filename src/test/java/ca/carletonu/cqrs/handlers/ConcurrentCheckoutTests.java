package ca.carletonu.cqrs.handlers;

import ca.carletonu.cqrs.commands.CheckoutCommand;
import ca.carletonu.models.Cart;
import ca.carletonu.models.Customer;
import ca.carletonu.models.Item;
import ca.carletonu.models.Shop;
import ca.carletonu.models.repositories.CartRepository;
import ca.carletonu.models.repositories.CustomerRepository;
import ca.carletonu.models.repositories.ProductRepository;
import ca.carletonu.models.repositories.ShopRepository;
import ca.carletonu.models.repositories.TransactionRepository;
import ca.carletonu.testsupport.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Two shoppers checking out the last one of an item at the same time (#67).
 *
 * Runs against the real database, because the bug lives in how two
 * transactions interleave there; a mocked repository cannot show it. Each
 * shopper is a different customer with a cart of their own, both holding the
 * same item, of which one is in stock.
 */
@IntegrationTest
class ConcurrentCheckoutTests {

    /** Long enough that a checkout which is not waiting on a lock has finished. */
    private static final long BLOCKED_FOR_MS = 500;

    @Autowired
    private CheckoutCommandHandler handler;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private ShopRepository shopRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private final ExecutorService threads = Executors.newFixedThreadPool(2);

    private Item lastLamp;
    private Customer ada;
    private Customer bo;

    @BeforeEach
    void setUp() {
        Shop shop = new Shop("Lantern Works", "Lamps", "Lighting", null);
        shop.addProduct(new Item("Last Lamp", "The only one left", 89.0, 1, "Lamp"));
        shop = shopRepository.save(shop);
        lastLamp = (Item) shop.getProducts().getFirst();

        ada = customerRepository.save(new Customer("Ada", "ada@example.com", "pw", "555", "1 Main St"));
        bo = customerRepository.save(new Customer("Bo", "bo@example.com", "pw", "556", "2 Main St"));

        // Both add it while it is still in stock: adding does not reserve it
        cartWithTheLamp(ada);
        cartWithTheLamp(bo);
    }

    @AfterEach
    void stopThreads() {
        threads.shutdownNow();
    }

    /**
     * Forces the interleaving that used to oversell. Ada's checkout passes the
     * stock check and is held open, still uncommitted, while Bo's starts. Bo's
     * then has to wait for Ada's lock instead of reading the stock of one
     * Ada has not yet written back, and once Ada commits, Bo is refused.
     *
     * Without the lock, Bo's checkout finishes while Ada's is held, both
     * succeed, and the stock ends at -1. That is the failure this pins down.
     */
    @Test
    void aSecondCheckoutWaitsForTheFirstAndIsThenRefused() throws Exception {
        CountDownLatch adaChecked = new CountDownLatch(1);
        CountDownLatch releaseAda = new CountDownLatch(1);

        Future<CheckoutResult> adaCheckout = threads.submit(() -> transactionTemplate.execute(status -> {
            CheckoutResult result = handler.handle(new CheckoutCommand(ada.getId()));
            adaChecked.countDown();
            await(releaseAda);
            return result;
        }));
        assertThat(adaChecked.await(10, TimeUnit.SECONDS)).as("Ada's checkout ran").isTrue();

        Future<CheckoutResult> boCheckout = threads.submit(() -> handler.handle(new CheckoutCommand(bo.getId())));

        assertThatThrownBy(() -> boCheckout.get(BLOCKED_FOR_MS, TimeUnit.MILLISECONDS))
                .as("Bo's checkout must wait for Ada's lock, not run alongside it")
                .isInstanceOf(TimeoutException.class);

        releaseAda.countDown();
        assertThat(adaCheckout.get(10, TimeUnit.SECONDS).itemCount()).isEqualTo(1);

        assertThatThrownBy(() -> boCheckout.get(10, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .cause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Checkout was refused: Last Lamp is out of stock.");

        assertOneSaleAndNoOversell();
        assertThat(cartRepository.findOpenCart(bo)).as("Bo keeps his cart").isPresent();
        assertThat(cartRepository.findOpenCart(ada)).as("Ada's cart is checked out").isEmpty();
    }

    /**
     * The race as the ticket states it: both checkouts released at the same
     * moment, with no help for either. Repeated, because which one wins is up
     * to the scheduler; the outcome must be the same every time.
     */
    @RepeatedTest(5)
    void twoCheckoutsAtOnceSellTheLastItemExactlyOnce() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        List<Future<CheckoutResult>> checkouts = new ArrayList<>();
        for (Customer shopper : List.of(ada, bo)) {
            checkouts.add(threads.submit(atTheSameTime(start, shopper)));
        }

        int succeeded = 0;
        List<Throwable> refusals = new ArrayList<>();
        for (Future<CheckoutResult> checkout : checkouts) {
            try {
                checkout.get(20, TimeUnit.SECONDS);
                succeeded++;
            } catch (ExecutionException e) {
                refusals.add(e.getCause());
            }
        }

        assertThat(succeeded).as("checkouts that went through").isEqualTo(1);
        // A refusal, the same one the shopper sees on the cart page, never a crash
        assertThat(refusals).singleElement()
                .isInstanceOf(IllegalArgumentException.class)
                .extracting(Throwable::getMessage).asString()
                .startsWith("Checkout was refused:");
        assertOneSaleAndNoOversell();
    }

    private Callable<CheckoutResult> atTheSameTime(CyclicBarrier start, Customer shopper) {
        return () -> {
            start.await(10, TimeUnit.SECONDS);
            return handler.handle(new CheckoutCommand(shopper.getId()));
        };
    }

    private void assertOneSaleAndNoOversell() {
        Item stored = (Item) productRepository.findById(lastLamp.getId()).orElseThrow();
        assertThat(stored.getQuantity()).as("stock left").isZero();
        assertThat(transactionRepository.count()).as("purchases recorded").isEqualTo(1);
    }

    private void cartWithTheLamp(Customer customer) {
        Cart cart = new Cart(customer);
        cart.addProduct(lastLamp, 1);
        cartRepository.save(cart);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting to be released");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
