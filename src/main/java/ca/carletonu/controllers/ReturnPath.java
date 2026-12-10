package ca.carletonu.controllers;

import java.util.regex.Pattern;

/**
 * Decides whether a submitted address is safe to send someone to after they
 * sign in.
 *
 * Only plain paths within this site are, such as /shops/3. Anything else,
 * including //example.com, which a browser reads as another site, is refused,
 * so a link to the sign-in page cannot be used to send people elsewhere.
 */
final class ReturnPath {

    private static final Pattern IN_APP = Pattern.compile("(/[A-Za-z0-9-]+)+");

    private ReturnPath() {
    }

    static boolean isSafe(String path) {
        return path != null && IN_APP.matcher(path).matches();
    }
}
