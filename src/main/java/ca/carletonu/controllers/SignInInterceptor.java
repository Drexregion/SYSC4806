package ca.carletonu.controllers;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.function.BooleanSupplier;

/**
 * Sends a visitor to the sign-in page when the page they asked for needs
 * someone signed in. WebConfig says which pages those are.
 *
 * One interceptor rather than a check in each controller method, so an
 * endpoint added under /cart later is covered without remembering to.
 */
class SignInInterceptor implements HandlerInterceptor {

    private final BooleanSupplier allowed;

    SignInInterceptor(BooleanSupplier allowed) {
        this.allowed = allowed;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if (allowed.getAsBoolean()) {
            return true;
        }
        String next = pageToReturnTo(request);
        response.sendRedirect(request.getContextPath() + "/login"
                + (ReturnPath.isSafe(next) ? "?next=" + next : ""));
        return false;
    }

    /**
     * A page that was asked for can be asked for again. A submitted form
     * cannot, so that returns to the page it was submitted from, which the
     * add-to-cart form already sends as returnTo.
     */
    private static String pageToReturnTo(HttpServletRequest request) {
        return "GET".equals(request.getMethod())
                ? request.getRequestURI().substring(request.getContextPath().length())
                : request.getParameter("returnTo");
    }
}
