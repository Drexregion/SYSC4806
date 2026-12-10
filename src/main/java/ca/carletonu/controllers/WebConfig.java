package ca.carletonu.controllers;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Which pages need someone signed in. Everything else, browsing included, is
 * open to everyone.
 */
@Configuration
class WebConfig implements WebMvcConfigurer {

    private final SignedInPerson signedInPerson;
    private final CurrentCustomer currentCustomer;
    private final CurrentSeller currentSeller;

    WebConfig(SignedInPerson signedInPerson, CurrentCustomer currentCustomer, CurrentSeller currentSeller) {
        this.signedInPerson = signedInPerson;
        this.currentCustomer = currentCustomer;
        this.currentSeller = currentSeller;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SignInInterceptor(() -> signedInPerson.find().isPresent()))
                .addPathPatterns("/account/**");
        registry.addInterceptor(new SignInInterceptor(() -> currentCustomer.find().isPresent()))
                .addPathPatterns("/cart/**", "/checkout/**", "/orders");
        registry.addInterceptor(new SignInInterceptor(() -> currentSeller.find().isPresent()))
                .addPathPatterns("/sellers/**");
    }
}
