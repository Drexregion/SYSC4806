package ca.carletonu.controllers;

import ca.carletonu.models.Cart;
import ca.carletonu.models.CartItem;
import ca.carletonu.models.Customer;
import ca.carletonu.models.Item;
import ca.carletonu.models.Product;
import ca.carletonu.models.repositories.CartItemRepository;
import ca.carletonu.models.repositories.CartRepository;
import ca.carletonu.models.repositories.CustomerRepository;
import ca.carletonu.models.repositories.ProductRepository;
import ca.carletonu.models.repositories.ShopRepository;
import ca.carletonu.models.Service;
import ca.carletonu.models.Shop;
import ca.carletonu.testsupport.IntegrationTest;
import ca.carletonu.testsupport.SignIn;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Add to cart over real HTTP, the path a shopper takes: press the button on a
 * shop or item page, land back on that page, and find the product in the cart.
 *
 * Every request is made by a signed-in customer. SignInIntegrationTests covers
 * adding to the cart signed out.
 */
@IntegrationTest
class AddToCartIntegrationTests {

    @Autowired
    private RestTestClient client;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private ShopRepository shopRepository;

    @Autowired
    private ProductRepository productRepository;

    private Customer shopper;
    private Shop shop;
    private Product lamp;
    private Product soldOut;
    private Product rewiring;

    @BeforeEach
    void setUp() {
        shopper = customerRepository.save(
                new Customer("Sam", "sam@example.com", "pw", "555", "1 Main St"));
        client = SignIn.as(client, shopper);

        // Saved on their own first so their ids are known here, then put in a
        // shop so the shop page has them to show.
        lamp = productRepository.save(new Item("Cart Test Lamp", "Brass", 89.0, 2, "Lamp"));
        soldOut = productRepository.save(new Item("Cart Test Sold Out", "None left", 12.0, 0, "Lamp"));
        rewiring = productRepository.save(new Service("Cart Test Rewiring", "Made safe", 45.0, 45));

        // The shop is saved empty first: saving a new shop persists it, and
        // persist cannot cascade onto products that are already saved. Once it
        // has an id the second save merges, which can.
        shop = shopRepository.save(new Shop("Cart Test Lamps", "Lamps for the cart tests", "Lighting", null));
        shop.addProduct(lamp);
        shop.addProduct(soldOut);
        shop.addProduct(rewiring);
        shop = shopRepository.save(shop);
    }

    @Test
    void addingFromTheShopPagePutsTheItemInTheCartAndReturnsToTheShop() {
        add(lamp, 1, "/shops/" + shop.getId())
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches("Location", ".*/shops/" + shop.getId() + "$");

        assertThat(openCartLines()).singleElement().satisfies(line -> {
            assertThat(line.getProduct().getId()).isEqualTo(lamp.getId());
            assertThat(line.getQuantity()).isEqualTo(1);
        });
    }

    @Test
    void addingFromTheItemPageReturnsToTheItem() {
        add(lamp, 1, "/products/" + lamp.getId())
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches("Location", ".*/products/" + lamp.getId() + "$");
    }

    @Test
    void addingTheSameProductTwiceRaisesTheQuantityInsteadOfAddingALine() {
        add(lamp, 1, null).expectStatus().is3xxRedirection();
        add(lamp, 1, null).expectStatus().is3xxRedirection();

        assertThat(openCartLines()).singleElement()
                .satisfies(line -> assertThat(line.getQuantity()).isEqualTo(2));
    }

    @Test
    void addingMoreThanTheStockIsRefusedWithAMessageAndWritesNothing() {
        add(lamp, 3, "/products/" + lamp.getId()).expectStatus().is3xxRedirection();

        assertThat(cartRepository.findByCustomerId(shopper.getId())).isEmpty();

        // The refusal is a flash message, so it shows on the page the
        // redirect lands on, in the same session.
        client.get().uri("/products/{id}", lamp.getId())
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("Only 2 of Cart Test Lamp in stock."));
    }

    @Test
    void aServiceIsAddedWithoutAStockCheck() {
        add(rewiring, 5, null).expectStatus().is3xxRedirection();

        assertThat(openCartLines()).singleElement()
                .satisfies(line -> assertThat(line.getQuantity()).isEqualTo(5));
    }

    @Test
    void aSuccessfulAddShowsWhatWasAddedOnThePage() {
        add(lamp, 1, "/shops/" + shop.getId()).expectStatus().is3xxRedirection();

        client.get().uri("/shops/{id}", shop.getId())
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("Added 1 × Cart Test Lamp to your cart."));
    }

    @Test
    void anUnknownProductIsNotFound() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("productId", String.valueOf(Long.MAX_VALUE));

        client.post().uri("/cart/items")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .exchange()
                .expectStatus().isNotFound();
    }

    @Test
    void anOutsideReturnAddressIsIgnored() {
        add(lamp, 1, "https://example.com/elsewhere")
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches("Location", ".*/products/" + lamp.getId() + "$");
    }

    @Test
    void theShopPageOffersAddToCartExceptOnItemsWithNoStock() {
        client.get().uri("/shops/{id}", shop.getId())
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> assertThat(body)
                        .contains("name=\"productId\" value=\"" + lamp.getId() + "\"")
                        .contains("name=\"productId\" value=\"" + rewiring.getId() + "\"")
                        .doesNotContain("name=\"productId\" value=\"" + soldOut.getId() + "\""));
    }

    @Test
    void theItemPageOffersAQuantityCappedAtTheStock() {
        client.get().uri("/products/{id}", lamp.getId())
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> assertThat(body)
                        .contains("action=\"/cart/items\"")
                        .contains("name=\"quantity\"")
                        .contains("max=\"2\""));
    }

    @Test
    void anItemWithNoStockHasNoAddToCartOnItsPage() {
        client.get().uri("/products/{id}", soldOut.getId())
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> assertThat(body).doesNotContain("action=\"/cart/items\""));
    }

    private RestTestClient.ResponseSpec add(Product product, int quantity, String returnTo) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("productId", String.valueOf(product.getId()));
        form.add("quantity", String.valueOf(quantity));
        if (returnTo != null) {
            form.add("returnTo", returnTo);
        }

        return client.post().uri("/cart/items")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .exchange();
    }

    /** Read through the line repository: a cart's own list loads lazily, outside any transaction here. */
    private List<CartItem> openCartLines() {
        Optional<Cart> cart = cartRepository.findOpenCart(shopper);
        assertThat(cart).isPresent();
        return cartItemRepository.findByCartId(cart.get().getId());
    }
}
