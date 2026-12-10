package ca.carletonu.testsupport;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One browser, for tests where several people use the same one in turn.
 * <p>
 * {@link SignIn#as} gives each person a client of their own, which cannot show
 * what happens when the second person signs in where the first one was. This
 * keeps the session cookie the way a browser does: it sends back the last one
 * the server set, across sign-ins and sign-outs, and does not follow redirects,
 * so a test sees where it was sent.
 */
public final class Browser {

    private static final String SESSION_COOKIE = "JSESSIONID";
    private static final Pattern ORIGIN = Pattern.compile("^https?://[^/]+");

    private final RestTestClient client;
    private String sessionCookie;

    public Browser(RestTestClient client) {
        this.client = client;
    }

    /** What came back: the status, where a redirect points (without the host), and the body. */
    public record Response(int status, String location, String body) {

        public boolean isRedirect() {
            return status >= 300 && status < 400;
        }
    }

    public Response get(String path) {
        return remember(client.get().uri(path)
                .accept(MediaType.TEXT_HTML)
                .headers(this::sendCookie)
                .exchange()
                .returnResult(String.class));
    }

    /** Submits a form. fields alternate name and value. */
    public Response post(String path, String... fields) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        for (int i = 0; i < fields.length; i += 2) {
            form.add(fields[i], fields[i + 1]);
        }
        return remember(client.post().uri(path)
                .accept(MediaType.TEXT_HTML)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .headers(this::sendCookie)
                .body(form)
                .exchange()
                .returnResult(String.class));
    }

    /** A page that has to open: 200 and HTML. Returns its body. */
    public String page(String path) {
        Response response = get(path);
        assertThat(response.status()).as("status of %s", path).isEqualTo(200);
        return response.body();
    }

    /** Signs in through the form and checks it worked: sent home. */
    public void signIn(String email, String password) {
        assertThat(post("/login", "email", email, "password", password).location())
                .as("where signing in as %s leads", email)
                .isEqualTo("/");
    }

    public void signOut() {
        assertThat(post("/logout").location()).isEqualTo("/");
    }

    /** The session cookie this browser holds, or null if it has none yet. */
    public String sessionCookie() {
        return sessionCookie;
    }

    private void sendCookie(HttpHeaders headers) {
        if (sessionCookie != null) {
            headers.set(HttpHeaders.COOKIE, sessionCookie);
        }
    }

    private Response remember(EntityExchangeResult<String> result) {
        List<String> setCookies = result.getResponseHeaders().getOrEmpty(HttpHeaders.SET_COOKIE);
        for (String setCookie : setCookies) {
            if (setCookie.startsWith(SESSION_COOKIE + "=")) {
                sessionCookie = setCookie.split(";", 2)[0];
            }
        }

        String location = result.getResponseHeaders().getFirst(HttpHeaders.LOCATION);
        return new Response(
                result.getStatus().value(),
                location == null ? null : ORIGIN.matcher(location).replaceFirst(""),
                result.getResponseBody() == null ? "" : result.getResponseBody());
    }
}
