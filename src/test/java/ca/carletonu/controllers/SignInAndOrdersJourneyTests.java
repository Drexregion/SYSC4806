package ca.carletonu.controllers;

import ca.carletonu.models.Customer;
import ca.carletonu.models.Item;
import ca.carletonu.models.Product;
import ca.carletonu.models.Seller;
import ca.carletonu.models.Shop;
import ca.carletonu.models.Transaction;
import ca.carletonu.models.repositories.CustomerRepository;
import ca.carletonu.models.repositories.SellerRepository;
import ca.carletonu.models.repositories.ShopRepository;
import ca.carletonu.models.repositories.TransactionRepository;
import ca.carletonu.testsupport.Browser;
import ca.carletonu.testsupport.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Sign in, sign out and the purchase history page working together (#68).
 * <p>
 * SignInIntegrationTests and OrdersPageIntegrationTests each test one feature
 * with a separate client per person. These use one {@link Browser} that people
 * take turns on, because the bug sign-in had to fix was the app standing in the
 * first customer in the database for everyone. Moving that problem rather than
 * fixing it would show up as one person seeing another's orders.
 * <p>
 * Someone else is saved first and has bought something, so a page that still
 * picks the first customer shows the "Heirloom Clock" and fails here.
 */
@IntegrationTest
class SignInAndOrdersJourneyTests {

    /** Bought by the first customer in the database, who never signs in here. */
    private static final String FIRST_CUSTOMERS_PURCHASE = "Heirloom Clock";

    @Autowired
    private RestTestClient client;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private SellerRepository sellerRepository;

    @Autowired
    private ShopRepository shopRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private Browser browser;
    private Product lamp;
    private Product atlas;

    @BeforeEach
    void setUp() {
        Seller ada = sellerRepository.save(new Seller("Ada Okafor", "ada@example.com", "seller-pw", "555-0100"));
        Customer first = customerRepository.save(
                new Customer("First Customer", "first@example.com", "first-pw", "555-0101", "1 Main St"));
        customerRepository.save(new Customer("Sam Rivera", "sam@example.com", "sam-pw", "555-0102", "2 Main St"));
        customerRepository.save(new Customer("Alex Chen", "alex@example.com", "alex-pw", "555-0103", "3 Main St"));

        Shop shop = new Shop("Lantern Works", "Lamps and books", "Home", ada);
        shop.addProduct(new Item("Brass Lamp", "Brass", 89.0, 10, "Lamp"));
        shop.addProduct(new Item("World Atlas", "1962 edition", 20.0, 10, "Book"));
        shop.addProduct(new Item(FIRST_CUSTOMERS_PURCHASE, "Wound by hand", 310.0, 10, "Clock"));
        shop = shopRepository.save(shop);
        lamp = productNamed(shop, "Brass Lamp");
        atlas = productNamed(shop, "World Atlas");

        transactionRepository.save(new Transaction(
                1L, shop, productNamed(shop, FIRST_CUSTOMERS_PURCHASE), first, 1, 310.0));

        browser = new Browser(client);
    }

    @Test
    void signingInLandsOnTheHomePageAsThatPerson() {
        browser.signIn("sam@example.com", "sam-pw");

        assertThat(browser.page("/"))
                .contains("Sam Rivera")
                .contains("Sign out");
        assertThat(browser.page("/orders")).contains("You haven't bought anything yet.");
    }

    @Test
    void aWrongPasswordIsRefusedAndSignsNobodyIn() {
        Browser.Response response = browser.post("/login", "email", "sam@example.com", "password", "wrong");

        assertThat(response.location()).isEqualTo("/login");
        assertThat(browser.page("/login")).contains("Wrong email or password.");
        assertThat(browser.page("/"))
                .doesNotContain("Sam Rivera")
                .doesNotContain("Sign out");
        assertThat(browser.get("/orders").location()).isEqualTo("/login?next=/orders");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/cart", "/orders"})
    void aSignedOutVisitorIsSentToSignInAndShownNobodysData(String path) {
        Browser.Response response = browser.get(path);

        assertThat(response.location()).isEqualTo("/login?next=" + path);
        assertThat(response.body()).doesNotContain(FIRST_CUSTOMERS_PURCHASE);
        assertThat(browser.page("/login")).doesNotContain(FIRST_CUSTOMERS_PURCHASE);
    }

    @Test
    void signingOutEndsTheSessionSoTheCartAndOrdersAreGone() {
        browser.signIn("sam@example.com", "sam-pw");
        buy(lamp, 1);
        String cookieWhileSignedIn = browser.sessionCookie();

        browser.signOut();

        assertThat(browser.get("/cart").location()).isEqualTo("/login?next=/cart");
        assertThat(browser.get("/orders").location()).isEqualTo("/login?next=/orders");
        assertThat(browser.page("/")).doesNotContain("Sam Rivera");

        // Someone who copied the cookie before sign-out gets nothing with it either
        Browser replay = new Browser(client.mutate().defaultHeader("Cookie", cookieWhileSignedIn).build());
        assertThat(replay.get("/orders").location()).isEqualTo("/login?next=/orders");
    }

    /**
     * The case #68 is for: two customers on one browser, one after the other,
     * each seeing only their own orders, and nobody seeing the first customer's.
     */
    @Test
    void twoCustomersOneAfterAnotherOnTheSameBrowserSeeOnlyTheirOwnOrders() {
        browser.signIn("sam@example.com", "sam-pw");
        buy(lamp, 2);
        assertThat(browser.page("/orders"))
                .contains("Brass Lamp", "$178.00")
                .doesNotContain("World Atlas", FIRST_CUSTOMERS_PURCHASE);
        browser.signOut();

        browser.signIn("alex@example.com", "alex-pw");
        assertThat(browser.page("/orders"))
                .contains("You haven't bought anything yet.")
                .doesNotContain("Brass Lamp", FIRST_CUSTOMERS_PURCHASE);
        buy(atlas, 1);
        assertThat(browser.page("/orders"))
                .contains("World Atlas", "$20.00")
                .doesNotContain("Brass Lamp", FIRST_CUSTOMERS_PURCHASE);
        browser.signOut();

        browser.signIn("sam@example.com", "sam-pw");
        assertThat(browser.page("/orders"))
                .contains("1 order, newest first", "Brass Lamp", "$178.00")
                .doesNotContain("World Atlas", FIRST_CUSTOMERS_PURCHASE);
    }

    /** Skipping sign-out and signing straight in as someone else must switch completely. */
    @Test
    void signingInAsSomeoneElseWithoutSigningOutSwitchesToThem() {
        browser.signIn("sam@example.com", "sam-pw");
        buy(lamp, 1);

        browser.signIn("alex@example.com", "alex-pw");

        assertThat(browser.page("/"))
                .contains("Alex Chen")
                .doesNotContain("Sam Rivera");
        assertThat(browser.page("/orders"))
                .contains("You haven't bought anything yet.")
                .doesNotContain("Brass Lamp");
        assertThat(browser.page("/cart")).contains("Your cart is empty.");
    }

    @Test
    void theOrdersPageShowsACheckoutFromThisTestWithItsTotal() {
        browser.signIn("sam@example.com", "sam-pw");
        browser.post("/cart/items", "productId", lamp.getId().toString(), "quantity", "2");
        browser.post("/cart/items", "productId", atlas.getId().toString(), "quantity", "1");

        assertThat(browser.post("/cart/checkout").location()).startsWith("/checkout/confirmation/");

        // One checkout is one order: 2 x $89.00 + 1 x $20.00
        assertThat(browser.page("/orders"))
                .contains("1 order, newest first")
                .contains("Brass Lamp", "World Atlas")
                .contains("$198.00");
    }

    @Test
    void aSellerHasNoOrdersPageAndIsToldWhy() {
        browser.signIn("ada@example.com", "seller-pw");

        Browser.Response response = browser.get("/orders");

        assertThat(response.location()).isEqualTo("/login?next=/orders");
        assertThat(browser.page(response.location()))
                // The notice is escaped HTML, so match past the apostrophe in "can't"
                .contains("Carts are for customers")
                .doesNotContain(FIRST_CUSTOMERS_PURCHASE);
    }

    private void buy(Product product, int quantity) {
        assertThat(browser.post("/cart/items",
                "productId", product.getId().toString(),
                "quantity", String.valueOf(quantity)).isRedirect()).isTrue();
        assertThat(browser.post("/cart/checkout").location()).startsWith("/checkout/confirmation/");
    }

    private static Product productNamed(Shop shop, String name) {
        return shop.getProducts().stream()
                .filter(product -> product.getName().equals(name))
                .findFirst()
                .orElseThrow();
    }
}
