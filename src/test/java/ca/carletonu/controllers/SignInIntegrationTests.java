package ca.carletonu.controllers;

import ca.carletonu.models.Customer;
import ca.carletonu.models.Item;
import ca.carletonu.models.Product;
import ca.carletonu.models.Seller;
import ca.carletonu.models.Shop;
import ca.carletonu.models.repositories.CartRepository;
import ca.carletonu.models.repositories.CustomerRepository;
import ca.carletonu.models.repositories.SellerRepository;
import ca.carletonu.models.repositories.ShopRepository;
import ca.carletonu.models.repositories.TransactionRepository;
import ca.carletonu.testsupport.IntegrationTest;
import ca.carletonu.testsupport.SignIn;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Signing in and out over real HTTP, and what each kind of visitor can reach.
 *
 * client stays signed out; asSam and asAda are signed in as the customer and
 * the seller.
 */
@IntegrationTest
class SignInIntegrationTests {

    @Autowired
    private RestTestClient client;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private SellerRepository sellerRepository;

    @Autowired
    private ShopRepository shopRepository;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private Customer sam;
    private Seller ada;
    private Shop shop;
    private Product lamp;
    private RestTestClient asSam;
    private RestTestClient asAda;

    @BeforeEach
    void setUp() {
        // Someone else comes first in both tables, so anything still using the
        // first row acts as the wrong person and fails here.
        customerRepository.save(new Customer("First Customer", "first@example.com", "other", "555", "1 Main St"));
        sellerRepository.save(new Seller("First Seller", "first.seller@example.com", "other", "555"));

        sam = customerRepository.save(new Customer("Sam Rivera", "sam@example.com", "demo", "555", "2 Main St"));
        ada = sellerRepository.save(new Seller("Ada Okafor", "ada@example.com", "demo", "555"));
        Shop lamps = new Shop("Lantern Works", "Lamps", "Lighting", ada);
        lamps.addProduct(new Item("Brass Lamp", "Brass", 89.0, 5, "Lamp"));
        shop = shopRepository.save(lamps);
        lamp = shop.getProducts().getFirst();

        asSam = SignIn.as(client, sam);
        asAda = SignIn.as(client, ada);
    }

    /** The acceptance criterion on #64, start to finish. */
    @Test
    void aCustomerSignsInBuysSignsOutAndThenCannotReachTheCart() {
        post(asSam, "/cart/items", "productId", lamp.getId().toString());
        assertThat(page(asSam, "/cart")).contains("Brass Lamp");

        assertThat(location(post(asSam, "/cart/checkout"))).startsWith("/checkout/confirmation/");
        assertThat(transactionRepository.findByCustomerOrderByDateDesc(sam)).hasSize(1);

        assertThat(location(post(asSam, "/logout"))).isEqualTo("/");

        // The same cookie as before: signing out ended the session, not just the page
        assertThat(location(get(asSam, "/cart"))).isEqualTo("/login?next=/cart");
    }

    @ParameterizedTest
    @CsvSource({
            "sam@example.com, wrong",
            "nobody@example.com, demo",
            "'', ''"
    })
    void aWrongEmailOrPasswordIsRefusedWithTheSameMessage(String email, String password) {
        RestTestClient.ResponseSpec response = post(client, "/login", "email", email, "password", password);
        var result = response.expectBody().returnResult();
        assertThat(result.getResponseHeaders().getLocation().getPath()).isEqualTo("/login");

        RestTestClient visitor = clientWithCookieFrom(result.getResponseHeaders());
        assertThat(page(visitor, "/login")).contains("Wrong email or password.").doesNotContain("Sign out");
        assertThat(location(get(visitor, "/cart"))).isEqualTo("/login?next=/cart");
    }

    @Test
    void theEmailIgnoresCaseAndSurroundingSpaces() {
        assertThat(location(post(client, "/login", "email", " Sam@Example.com ", "password", "demo"))).isEqualTo("/");
    }

    @Test
    void signingInGivesTheSessionANewId() {
        String before = sessionCookieFrom(post(client, "/login", "email", "x", "password", "x"));
        String after = sessionCookieFrom(post(
                client.mutate().defaultHeader(HttpHeaders.COOKIE, before).build(),
                "/login", "email", "sam@example.com", "password", "demo"));

        assertThat(after).isNotEqualTo(before);
    }

    @Test
    void signingInReturnsToThePageItWasNeededFor() {
        String login = location(post(client, "/cart/items",
                "productId", lamp.getId().toString(), "returnTo", "/shops/" + shop.getId()));
        assertThat(login).isEqualTo("/login?next=/shops/" + shop.getId());
        assertThat(page(client, login))
                .contains("Sign in to continue.")
                .contains("name=\"next\" value=\"/shops/" + shop.getId() + "\"");

        assertThat(location(post(client, "/login", "email", "sam@example.com", "password", "demo",
                "next", "/shops/" + shop.getId()))).isEqualTo("/shops/" + shop.getId());
    }

    @Test
    void signingInNeverLeadsToAnotherSite() {
        assertThat(location(post(client, "/login", "email", "sam@example.com", "password", "demo",
                "next", "//example.com"))).isEqualTo("/");
    }

    @Test
    void signedOutNothingIsAddedOrBought() {
        assertThat(location(post(client, "/cart/items", "productId", lamp.getId().toString()))).startsWith("/login");
        assertThat(location(post(client, "/cart/checkout"))).startsWith("/login");

        assertThat(cartRepository.count()).isZero();
    }

    @Test
    void signedOutNoShopIsCreated() {
        assertThat(location(get(client, "/sellers/" + ada.getId() + "/shops/new"))).startsWith("/login");
        assertThat(location(post(client, "/sellers/" + ada.getId() + "/shops",
                "name", "Sneaky", "description", "x", "type", "x"))).startsWith("/login");

        assertThat(shopRepository.count()).isEqualTo(1);
    }

    @Test
    void browsingWorksSignedOut() {
        for (String path : new String[]{"/", "/shops", "/shops/search?q=lantern", "/catalogue",
                "/shops/" + shop.getId(), "/products/" + lamp.getId()}) {
            assertThat(page(client, path)).as(path).contains("href=\"/login\">Sign in</a>");
        }
    }

    @Test
    void eachCustomerHasTheirOwnCart() {
        Customer bo = customerRepository.save(new Customer("Bo", "bo@example.com", "demo", "555", "3 Main St"));
        post(asSam, "/cart/items", "productId", lamp.getId().toString());

        assertThat(page(SignIn.as(client, bo), "/cart")).contains("Your cart is empty.");
        assertThat(cartRepository.findOpenCart(sam)).isPresent();
    }

    @Test
    void aSellerHasNoCartAndIsToldWhy() {
        String login = location(get(asAda, "/cart"));

        assertThat(login).isEqualTo("/login?next=/cart");
        assertThat(page(asAda, login)).contains("Carts are for customers");
    }

    @Test
    void aCustomerCannotOpenAShop() {
        assertThat(location(get(asSam, "/sellers/" + ada.getId() + "/shops/new"))).startsWith("/login");
        assertThat(page(asSam, "/")).doesNotContain("/shops/new");
    }

    @Test
    void aSellerCreatesShopsAsThemselvesOnly() {
        Seller marcus = sellerRepository.save(new Seller("Marcus", "marcus@example.com", "demo", "555"));

        assertThat(page(asAda, "/")).contains("href=\"/sellers/" + ada.getId() + "/shops/new\"");
        assertThat(location(post(asAda, "/sellers/" + marcus.getId() + "/shops",
                "name", "Not Mine", "description", "x", "type", "x"))).isEqualTo("/");

        assertThat(shopRepository.count()).isEqualTo(1);
    }

    @Test
    void theNavShowsWhoIsSignedIn() {
        assertThat(page(asSam, "/"))
                .contains("Sam Rivera")
                .contains("action=\"/logout\"")
                .doesNotContain("href=\"/login\">Sign in</a>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/customers", "/api/sellers", "/api/persons"})
    void theApiDoesNotPublishPasswords(String path) {
        assertThat(page(client, path)).contains("@example.com").doesNotContain("password").doesNotContain("demo");
    }

    private static RestTestClient.ResponseSpec get(RestTestClient as, String path) {
        return as.get().uri(path).exchange();
    }

    /** Posts a form of name, value, name, value... */
    private static RestTestClient.ResponseSpec post(RestTestClient as, String path, String... fields) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        for (int i = 0; i < fields.length; i += 2) {
            form.add(fields[i], fields[i + 1]);
        }
        return as.post().uri(path)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .exchange();
    }

    private static String page(RestTestClient as, String path) {
        return get(as, path)
                .expectStatus().isOk()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
    }

    /** Where a response redirects to, without the host Tomcat may put in front. */
    private static String location(RestTestClient.ResponseSpec response) {
        String location = response.expectStatus().is3xxRedirection()
                .expectBody().returnResult()
                .getResponseHeaders().getFirst(HttpHeaders.LOCATION);
        return Pattern.compile("^http://localhost:\\d+").matcher(location).replaceFirst("");
    }

    private RestTestClient clientWithCookieFrom(HttpHeaders headers) {
        return client.mutate().defaultHeader(HttpHeaders.COOKIE, cookie(headers)).build();
    }

    private static String sessionCookieFrom(RestTestClient.ResponseSpec response) {
        return cookie(response.expectBody().returnResult().getResponseHeaders());
    }

    private static String cookie(HttpHeaders headers) {
        return headers.getFirst(HttpHeaders.SET_COOKIE).split(";", 2)[0];
    }
}
