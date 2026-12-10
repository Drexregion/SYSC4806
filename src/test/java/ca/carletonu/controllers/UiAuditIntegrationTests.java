package ca.carletonu.controllers;

import ca.carletonu.models.Customer;
import ca.carletonu.models.Item;
import ca.carletonu.models.Person;
import ca.carletonu.models.repositories.CustomerRepository;
import ca.carletonu.models.repositories.SellerRepository;
import ca.carletonu.models.repositories.ShopRepository;
import ca.carletonu.models.Seller;
import ca.carletonu.models.Service;
import ca.carletonu.models.Shop;
import ca.carletonu.testsupport.IntegrationTest;
import ca.carletonu.testsupport.SignIn;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The milestone rule that the UI has no dangling links, checked by crawling.
 *
 * Starting from the home page, follows every link a page renders and asserts
 * that each one answers 200 with a real page, and that every page carries the
 * same navigation. A link to a feature that is not built fails here.
 *
 * The links differ by who is looking, so the crawl is done signed out, as a
 * customer and as a seller.
 */
@IntegrationTest
class UiAuditIntegrationTests {

    private static final Pattern LINK = Pattern.compile("href=\"(/[^\"#]*)\"");
    private static final List<String> NAV = List.of(
            "href=\"/\">Home</a>",
            "href=\"/shops\">All shops</a>",
            "href=\"/catalogue\">Catalogue</a>",
            "href=\"/cart\">Cart</a>");

    @Autowired
    private RestTestClient client;

    @Autowired
    private SellerRepository sellerRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private ShopRepository shopRepository;

    private Customer customer;
    private Seller seller;

    @BeforeEach
    void setUp() {
        customer = customerRepository.save(new Customer("Sam", "sam@example.com", "pw", "555", "1 Main St"));
        seller = sellerRepository.save(new Seller("Ada", "ada@example.com", "pw", "555-0100"));

        Shop shop = new Shop("Lantern Works", "Lamps", "Lighting", seller);
        shop.addProduct(new Item("Brass Lamp", "Brass", 89.0, 5, "Lamp"));
        shop.addProduct(new Item("Sold Out Lamp", "Gone", 50.0, 0, "Lamp"));
        shop.addProduct(new Service("Rewiring", "Made safe", 45.0, 45));
        shopRepository.save(shop);
        shopRepository.save(new Shop("Empty Shop", "Nothing yet", "General", seller));
    }

    @Test
    void everyLinkOpensARealPageSignedOut() {
        Map<String, String> pages = crawl("/");

        assertReachesBrowsing(pages);
        assertThat(pages.keySet()).contains("/login");
        assertThat(pages.get("/cart")).contains("Sign in to continue.");
        assertThat(pages.keySet()).noneMatch(path -> path.startsWith("/sellers/"));
    }

    @Test
    void everyLinkOpensARealPageAsACustomer() {
        signInAs(customer);
        Map<String, String> pages = crawl("/");

        assertReachesBrowsing(pages);
        assertThat(pages.get("/cart")).contains("Your cart is empty.");
        assertThat(pages.keySet()).contains("/account");
        assertThat(pages.keySet()).noneMatch(path -> path.startsWith("/sellers/"));
    }

    @Test
    void everyLinkOpensARealPageAsASeller() {
        signInAs(seller);
        Map<String, String> pages = crawl("/");

        assertReachesBrowsing(pages);
        assertThat(pages.keySet()).contains("/account", "/sellers/" + seller.getId() + "/shops/new");
    }

    @Test
    void everyPageHasTheSameNavigation() {
        assertNavigationOnEveryPage("href=\"/login\">Sign in</a>");
        signInAs(customer);
        assertNavigationOnEveryPage(">Sign out</button>");
    }

    @Test
    void emptyStatesShowAMessageAndAWayOn() {
        signInAs(customer);
        assertThat(page("/cart")).contains("Your cart is empty.").contains("href=\"/shops\"");
        assertThat(page("/shops/search?q=zzzz-no-match")).contains("No shops match");
        assertThat(page("/catalogue?q=zzzz-no-match")).contains("class=\"empty\"");
    }

    private void signInAs(Person person) {
        client = SignIn.as(client, person);
    }

    private static void assertReachesBrowsing(Map<String, String> pages) {
        assertThat(pages.keySet()).contains("/", "/shops", "/catalogue", "/cart");
        assertThat(pages.keySet()).anyMatch(path -> path.startsWith("/shops/"));
        assertThat(pages.keySet()).anyMatch(path -> path.startsWith("/products/"));
    }

    private void assertNavigationOnEveryPage(String signInOrOut) {
        Map<String, String> pages = crawl("/");
        pages.put("/shops/search?q=lamp", page("/shops/search?q=lamp"));

        pages.forEach((path, body) -> {
            for (String link : NAV) {
                assertThat(body).as("nav on " + path).contains(link);
            }
            assertThat(body).as("nav on " + path).contains(signInOrOut);
        });
    }

    /** Breadth-first over every in-app link, asserting each answers 200 with HTML. */
    private Map<String, String> crawl(String start) {
        Map<String, String> pages = new LinkedHashMap<>();
        Deque<String> queue = new ArrayDeque<>(List.of(start));
        while (!queue.isEmpty()) {
            String path = queue.removeFirst();
            if (pages.containsKey(path)) {
                continue;
            }
            String body = page(path);
            pages.put(path, body);
            Matcher links = LINK.matcher(body);
            while (links.find()) {
                String link = links.group(1);
                if (!link.startsWith("/css/") && !pages.containsKey(link)) {
                    queue.addLast(link);
                }
            }
        }
        return pages;
    }

    /**
     * The page a link opens. One that needs someone signed in opens the
     * sign-in page instead, which is followed here as a browser would; a
     * redirect to anywhere else fails.
     */
    private String page(String path) {
        EntityExchangeResult<String> result = open(path);
        if (result.getStatus().is3xxRedirection()) {
            URI location = result.getResponseHeaders().getLocation();
            assertThat(location.getPath()).as("redirect from " + path).isEqualTo("/login");
            result = open(location.getPath() + "?" + location.getQuery());
        }

        assertThat(result.getStatus().value()).as(path).isEqualTo(200);
        assertThat(result.getResponseHeaders().getContentType().isCompatibleWith(MediaType.TEXT_HTML)).as(path).isTrue();
        assertThat(result.getResponseBody()).as(path).doesNotContain("Whitelabel Error Page");
        return result.getResponseBody();
    }

    private EntityExchangeResult<String> open(String path) {
        return client.get().uri(path)
                .accept(MediaType.TEXT_HTML)
                .exchange()
                .expectBody(String.class)
                .returnResult();
    }
}
