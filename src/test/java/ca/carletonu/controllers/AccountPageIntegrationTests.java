package ca.carletonu.controllers;

import ca.carletonu.models.Customer;
import ca.carletonu.models.Item;
import ca.carletonu.models.Person;
import ca.carletonu.models.Seller;
import ca.carletonu.models.Shop;
import ca.carletonu.models.Transaction;
import ca.carletonu.models.repositories.CustomerRepository;
import ca.carletonu.models.repositories.PersonRepository;
import ca.carletonu.models.repositories.SellerRepository;
import ca.carletonu.models.repositories.ShopRepository;
import ca.carletonu.models.repositories.TransactionRepository;
import ca.carletonu.testsupport.IntegrationTest;
import ca.carletonu.testsupport.SignIn;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The account page over real HTTP, as a customer, as a seller and signed out.
 * UpdateAccountCommandHandlerTests covers each rule for an edit.
 */
@IntegrationTest
class AccountPageIntegrationTests {

    @Autowired
    private RestTestClient client;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private SellerRepository sellerRepository;

    @Autowired
    private PersonRepository personRepository;

    @Autowired
    private ShopRepository shopRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private Customer sam;
    private Seller ada;

    @BeforeEach
    void setUp() {
        sam = customerRepository.save(new Customer("Sam", "sam@example.com", "demo", "555-0188", "1 Main St"));
        ada = sellerRepository.save(new Seller("Ada", "ada@example.com", "demo", "555-0100"));
    }

    @Test
    void signedOutGoesToSignInAndNothingIsChanged() {
        client.get().uri("/account").exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches("Location", ".*/login\\?next=/account$");

        post(client, "Someone", "1").expectHeader().valueMatches("Location", ".*/login$");
        assertThat(personRepository.findAll()).extracting(Person::getName).containsExactlyInAnyOrder("Sam", "Ada");
    }

    @Test
    void aCustomerSeesTheirDetailsAndNoShops() {
        assertThat(accountPage(SignIn.as(client, sam)))
                .contains("value=\"Sam\"", "value=\"555-0188\"", "sam@example.com", "Customer")
                .contains("accounts can't be deleted")
                .doesNotContain("Your shops")
                .doesNotContain("demo");
    }

    @Test
    void aSellerSeesOnlyTheirOwnShops() {
        Seller marcus = sellerRepository.save(new Seller("Marcus", "marcus@example.com", "demo", "555"));
        Shop lamps = shopRepository.save(new Shop("Lantern Works", "Lamps", "Lighting", ada));
        shopRepository.save(new Shop("Maple Books", "Books", "Books", marcus));

        assertThat(accountPage(SignIn.as(client, ada)))
                .contains("Your shops", "Lantern Works", "href=\"/shops/" + lamps.getId() + "\"")
                .contains("href=\"/sellers/" + ada.getId() + "/shops/new\"")
                .doesNotContain("Maple Books")
                .doesNotContain("Recent orders");
    }

    @Test
    void aSellerWithNoShopsIsToldSo() {
        assertThat(accountPage(SignIn.as(client, ada)))
                .contains("You haven't opened a shop yet.", "Create a shop");
    }

    @Test
    void aCustomerWithNoOrdersIsToldSo() {
        assertThat(accountPage(SignIn.as(client, sam)))
                .contains("Recent orders", "You haven't bought anything yet.")
                .doesNotContain("See all orders");
    }

    @Test
    void anOrderShowsItsTotalAndLinksToItsConfirmationPage() {
        RestTestClient asSam = SignIn.as(client, sam);
        asSam.post().uri("/cart/items")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("productId=" + aLampForSale().getId() + "&quantity=2")
                .exchange()
                .expectStatus().is3xxRedirection();
        String confirmation = asSam.post().uri("/cart/checkout")
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectBody().returnResult()
                .getResponseHeaders().getLocation().getPath();

        assertThat(accountPage(asSam))
                .contains("href=\"" + confirmation + "\"", "2 items", "$178.00")
                .contains("href=\"/orders\">See all orders</a>")
                .doesNotContain("You haven't bought anything yet.");
        asSam.get().uri(confirmation).exchange().expectStatus().isOk();
    }

    @Test
    void onlyTheirOwnLastThreeOrdersAreListedNewestFirst() {
        Customer bo = customerRepository.save(new Customer("Bo", "bo@example.com", "demo", "555", "2 Main St"));
        Item lamp = aLampForSale();
        for (long cartId = 901; cartId <= 904; cartId++) {
            purchase(sam, lamp, cartId);
        }
        purchase(bo, lamp, 905);

        assertThat(accountPage(SignIn.as(client, sam)))
                .containsSubsequence("Order 904", "Order 903", "Order 902")
                .doesNotContain("Order 901")
                .doesNotContain("Order 905");
    }

    @Test
    void anEditIsSavedAndShowsInTheNav() {
        RestTestClient asSam = SignIn.as(client, sam);

        post(asSam, "Sam Rivera", "613-555-0199").expectHeader().valueMatches("Location", ".*/account$");

        assertThat(accountPage(asSam))
                .contains("Your details were saved.", "value=\"613-555-0199\"")
                .contains("href=\"/account\">Sam Rivera</a>");
        assertThat(personRepository.findById(sam.getId()).orElseThrow().getName()).isEqualTo("Sam Rivera");
        assertThat(personRepository.findById(ada.getId()).orElseThrow().getName()).isEqualTo("Ada");
    }

    @Test
    void aRefusedEditSaysWhyKeepsWhatWasTypedAndSavesNothing() {
        RestTestClient asSam = SignIn.as(client, sam);

        post(asSam, " ", "613-555-0199");

        assertThat(accountPage(asSam)).contains("Name is required.", "value=\"613-555-0199\"");
        assertThat(personRepository.findById(sam.getId()).orElseThrow().getPhone()).isEqualTo("555-0188");
    }

    @Test
    void aClearedPhoneStaysClearedWhenTheEditIsRefused() {
        RestTestClient asSam = SignIn.as(client, sam);

        post(asSam, "", "");

        assertThat(accountPage(asSam)).contains("Name is required.").doesNotContain("555-0188");
    }

    @Test
    void anythingElseInTheRequestIsIgnored() {
        MultiValueMap<String, String> form = form("Sam", "555-0188");
        form.add("id", ada.getId().toString());
        form.add("email", "new@example.com");
        form.add("password", "new");
        post(SignIn.as(client, sam), form);

        Person unchanged = personRepository.findById(sam.getId()).orElseThrow();
        assertThat(unchanged.getEmail()).isEqualTo("sam@example.com");
        assertThat(unchanged.getPassword()).isEqualTo("demo");
        assertThat(personRepository.findById(ada.getId()).orElseThrow().getName()).isEqualTo("Ada");
    }

    private Item aLampForSale() {
        Shop lamps = new Shop("Lantern Works", "Lamps", "Lighting", ada);
        lamps.addProduct(new Item("Brass Lamp", "Brass", 89.0, 5, "Lamp"));
        return (Item) shopRepository.save(lamps).getProducts().getFirst();
    }

    /** A purchase as checkout records it. A higher cart id is a later date, so no two tie. */
    private void purchase(Customer customer, Item item, long cartId) {
        Shop shop = shopRepository.findFirstByProducts_Id(item.getId()).orElseThrow();
        Transaction purchase = new Transaction(cartId, shop, item, customer, 1, 89.0);
        ReflectionTestUtils.setField(purchase, "date", new Date(cartId * 100_000_000));
        transactionRepository.save(purchase);
    }

    private static RestTestClient.ResponseSpec post(RestTestClient as, String name, String phone) {
        return post(as, form(name, phone));
    }

    private static RestTestClient.ResponseSpec post(RestTestClient as, MultiValueMap<String, String> form) {
        return as.post().uri("/account")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .exchange()
                .expectStatus().is3xxRedirection();
    }

    private static MultiValueMap<String, String> form(String name, String phone) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("name", name);
        form.add("phone", phone);
        return form;
    }

    private static String accountPage(RestTestClient as) {
        return as.get().uri("/account")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
    }
}
