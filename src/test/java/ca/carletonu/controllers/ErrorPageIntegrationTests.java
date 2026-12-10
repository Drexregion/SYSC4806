package ca.carletonu.controllers;

import ca.carletonu.models.Customer;
import ca.carletonu.models.repositories.CustomerRepository;
import ca.carletonu.testsupport.IntegrationTest;
import ca.carletonu.testsupport.SignIn;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.web.bind.annotation.GetMapping;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every error a browser can reach renders the app's own error page, never
 * Spring Boot's Whitelabel page, and never shows exception details.
 */
@IntegrationTest
@Import(ErrorPageIntegrationTests.FailingController.class)
class ErrorPageIntegrationTests {

    private static final String WHITELABEL = "Whitelabel Error Page";

    @Autowired
    private RestTestClient client;

    @Autowired
    private CustomerRepository customerRepository;

    @Test
    void unknownProductShowsStyledNotFoundPage() {
        assertNotFoundPage(get("/products/999999", HttpStatus.NOT_FOUND));
    }

    @Test
    void unknownShopShowsStyledNotFoundPage() {
        assertNotFoundPage(get("/shops/999999", HttpStatus.NOT_FOUND));
    }

    @Test
    void unmappedUrlShowsStyledNotFoundPage() {
        assertNotFoundPage(get("/no-such-page", HttpStatus.NOT_FOUND));
    }

    @Test
    void addingAMissingProductToTheCartShowsStyledNotFoundPage() {
        Customer shopper = customerRepository.save(new Customer("Sam", "sam@example.com", "pw", "555", "1 Main St"));

        String body = SignIn.as(client, shopper).post().uri("/cart/items")
                .accept(MediaType.TEXT_HTML)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("productId=999999")
                .exchange()
                .expectStatus().isNotFound()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertNotFoundPage(body);
    }

    @Test
    void addingAProductToAMissingShopShowsStyledNotFoundPage() {
        String body = client.post().uri("/shops/999999/products")
                .accept(MediaType.TEXT_HTML)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("kind=ITEM&name=Mug&description=Ceramic&price=10&quantity=1&productType=Kitchen")
                .exchange()
                .expectStatus().isNotFound()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertNotFoundPage(body);
    }

    @Test
    void badRequestShowsStyledClientErrorPage() {
        String body = get("/products/not-a-number", HttpStatus.BAD_REQUEST);

        assertThat(body)
                .doesNotContain(WHITELABEL)
                .contains("That request didn't work")
                .contains("href=\"/catalogue\"");
    }

    @Test
    void uncaughtExceptionShowsStyledServerErrorWithoutDetails() {
        String body = get("/test-only/explode", HttpStatus.INTERNAL_SERVER_ERROR);

        assertThat(body)
                .doesNotContain(WHITELABEL)
                .contains("<title>Something went wrong - Mini-Shopify</title>")
                .contains("Something went wrong on our end")
                .contains("href=\"/catalogue\"")
                .doesNotContain(FailingController.SECRET_MESSAGE)
                .doesNotContain("IllegalStateException")
                .doesNotContain("at ca.carletonu");
    }

    @Test
    void restApiStillAnswersWithoutTheHtmlPage() {
        String body = client.get().uri("/api/shops/999999")
                .accept(MediaType.APPLICATION_JSON)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(body == null ? "" : body).doesNotContain("<html");
    }

    private void assertNotFoundPage(String body) {
        assertThat(body)
                .doesNotContain(WHITELABEL)
                .contains("<title>Page not found - Mini-Shopify</title>")
                .contains("We couldn't find that page")
                .contains("href=\"/catalogue\"")
                .contains("href=\"/\"")
                .doesNotContain("Exception");
    }

    private String get(String uri, HttpStatus expected) {
        return client.get().uri(uri)
                .accept(MediaType.TEXT_HTML)
                .exchange()
                .expectStatus().isEqualTo(expected)
                .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_HTML)
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
    }

    @Controller
    static class FailingController {

        static final String SECRET_MESSAGE = "internal detail that must not reach the page";

        @GetMapping("/test-only/explode")
        String explode() {
            throw new IllegalStateException(SECRET_MESSAGE);
        }
    }
}
