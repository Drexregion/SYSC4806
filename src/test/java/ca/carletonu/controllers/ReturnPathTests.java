package ca.carletonu.controllers;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ReturnPathTests {

    @ParameterizedTest
    @ValueSource(strings = {"/cart", "/shops/3", "/products/12", "/sellers/1/shops/new"})
    void pagesOnThisSiteAreSafe(String path) {
        assertThat(ReturnPath.isSafe(path)).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"//example.com", "https://example.com", "/\\example.com", "/shops/../..",
            "/shops?x=//example.com", "/shops\r\nSet-Cookie: a=b", "cart", "/{id}"})
    void anythingElseIsNot(String path) {
        assertThat(ReturnPath.isSafe(path)).isFalse();
    }
}
