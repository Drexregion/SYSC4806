package ca.carletonu.testsupport;

import ca.carletonu.models.Person;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Signs in through the real form, for tests of pages that need someone signed in.
 */
public final class SignIn {

    private SignIn() {
    }

    /**
     * A client whose every request is made as this person, who has to be saved
     * already. The client passed in is left signed out.
     */
    public static RestTestClient as(RestTestClient client, Person person) {
        return client.mutate().defaultHeader(HttpHeaders.COOKIE, sessionCookie(client, person)).build();
    }

    /** The session cookie signing in gives back, as a Cookie header value. */
    public static String sessionCookie(RestTestClient client, Person person) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("email", person.getEmail());
        form.add("password", person.getPassword());

        String setCookie = client.post().uri("/login")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().valueMatches("Location", ".*/$")
                .expectBody().returnResult()
                .getResponseHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).isNotNull();
        return setCookie.split(";", 2)[0];
    }
}
