package ca.carletonu.controllers;

import ca.carletonu.models.Customer;
import ca.carletonu.models.Item;
import ca.carletonu.models.Product;
import ca.carletonu.models.Service;
import ca.carletonu.models.Shop;
import ca.carletonu.models.Transaction;
import ca.carletonu.models.repositories.CustomerRepository;
import ca.carletonu.models.repositories.ProductRepository;
import ca.carletonu.models.repositories.ShopRepository;
import ca.carletonu.models.repositories.TransactionRepository;
import ca.carletonu.testsupport.IntegrationTest;
import ca.carletonu.testsupport.SignIn;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The purchase history page over real HTTP: check out from the cart the way a
 * shopper does, then open /orders and see what was bought. Every test is
 * signed in as the shopper, except the one checking the page needs it.
 */
@IntegrationTest
class OrdersPageIntegrationTests {

    @Autowired
    private RestTestClient signedOut;

    private RestTestClient client;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private ShopRepository shopRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private Customer shopper;
    private Shop lamps;
    private Shop books;
    private Product lamp;
    private Product rewiring;
    private Product atlas;

    @BeforeEach
    void setUp() {
        shopper = customerRepository.save(new Customer("Sam", "sam@example.com", "pw", "555", "1 Main St"));
        client = SignIn.as(signedOut, shopper);

        lamp = productRepository.save(new Item("Brass Lamp", "Brass", 89.0, 5, "Lamp"));
        rewiring = productRepository.save(new Service("Rewiring", "Made safe", 45.0, 45));
        atlas = productRepository.save(new Item("World Atlas", "1962 edition", 20.0, 3, "Book"));

        lamps = shopRepository.save(new Shop("Lantern Works", "Lamps", "Lighting", null));
        lamps.addProduct(lamp);
        lamps.addProduct(rewiring);
        lamps = shopRepository.save(lamps);

        books = shopRepository.save(new Shop("Maple Books", "Books", "Books", null));
        books.addProduct(atlas);
        books = shopRepository.save(books);
    }

    @Test
    void sendsSomeoneSignedOutToTheSignInPage() {
        signedOut.get().uri("/orders")
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().value("Location", location -> assertThat(location).contains("/login"));
    }

    @Test
    void showsAnEmptyStateBeforeAnyPurchase() {
        assertThat(ordersPage())
                .contains("<title>Your orders - Mini-Shopify</title>")
                .contains("You haven't bought anything yet.")
                .contains("href=\"/shops\"")
                .doesNotContain("class=\"order-line\"");
    }

    @Test
    void showsACheckedOutOrderWithItsLinesAndTotal() {
        addToCart(lamp, 2);
        addToCart(rewiring, 1);
        checkout();

        assertThat(ordersPage())
                .contains("1 order, newest first")
                .contains("3 items")
                .contains("Brass Lamp")
                .contains("Rewiring")
                .contains("Lantern Works")
                .contains("href=\"/products/" + lamp.getId() + "\"")
                .contains("href=\"/shops/" + lamps.getId() + "\"")
                .contains("$89.00")
                .contains("$178.00")
                .contains("$223.00")
                .doesNotContain("You haven't bought anything yet.");
    }

    @Test
    void groupsEachCheckoutIntoOneOrderNewestFirst() {
        addToCart(lamp, 1);
        addToCart(rewiring, 1);
        checkout();

        addToCart(atlas, 2);
        checkout();

        String body = ordersPage();

        assertThat(body).contains("2 orders, newest first");
        assertThat(body.split("class=\"order\"", -1)).hasSize(3);
        assertThat(body.split("class=\"order-line\"", -1)).hasSize(4);
        assertThat(body.indexOf("World Atlas")).isLessThan(body.indexOf("Brass Lamp"));
        assertThat(body).contains("$134.00").contains("$40.00");
    }

    @Test
    void keepsThePricePaidWhenTheProductPriceChangesLater() {
        addToCart(lamp, 1);
        checkout();

        lamp.setPrice(150.0);
        productRepository.save(lamp);

        assertThat(ordersPage())
                .contains("$89.00")
                .doesNotContain("$150.00");
    }

    @Test
    void showsOnlyTheCurrentCustomersPurchases() {
        Customer other = customerRepository.save(new Customer("Alex", "alex@example.com", "pw", "556", "2 Main St"));
        transactionRepository.save(new Transaction(999L, books, atlas, other, 1, 20.0));

        assertThat(ordersPage())
                .contains("You haven't bought anything yet.")
                .doesNotContain("World Atlas");
    }

    @Test
    void everyPageLinksToTheOrdersPage() {
        for (String path : new String[]{"/", "/shops", "/catalogue", "/cart", "/orders",
                "/shops/" + lamps.getId(), "/products/" + lamp.getId()}) {
            String body = client.get().uri(path)
                    .exchange()
                    .expectStatus().isOk()
                    .expectBody(String.class)
                    .returnResult()
                    .getResponseBody();
            assertThat(body).as(path).contains("href=\"/orders\"");
        }
    }

    private void addToCart(Product product, int quantity) {
        client.post().uri("/cart/items")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("productId=" + product.getId() + "&quantity=" + quantity)
                .exchange()
                .expectStatus().is3xxRedirection();
    }

    private void checkout() {
        client.post().uri("/cart/checkout")
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().value("Location", location -> assertThat(location).contains("/checkout/confirmation/"));
    }

    private String ordersPage() {
        return client.get().uri("/orders")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_HTML)
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
    }
}
