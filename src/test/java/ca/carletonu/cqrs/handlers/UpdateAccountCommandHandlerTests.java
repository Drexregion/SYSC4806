package ca.carletonu.cqrs.handlers;

import ca.carletonu.cqrs.commands.UpdateAccountCommand;
import ca.carletonu.models.Customer;
import ca.carletonu.models.repositories.PersonRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UpdateAccountCommandHandlerTests {

    private static final String LONGEST = "x".repeat(UpdateAccountCommandHandler.MAX_LENGTH);

    private PersonRepository personRepository;
    private UpdateAccountCommandHandler handler;
    private Customer sam;

    @BeforeEach
    void setUp() {
        personRepository = mock(PersonRepository.class);
        handler = new UpdateAccountCommandHandler(personRepository);
        sam = new Customer("Sam", "sam@example.com", "demo", "555", "1 Main St");
        when(personRepository.findById(1L)).thenReturn(Optional.of(sam));
    }

    @Test
    void savesTheTrimmedNameAndPhoneAndNothingElse() {
        handler.handle(new UpdateAccountCommand(1L, "  Sam Rivera ", " 613-555-0188 "));

        verify(personRepository).save(sam);
        assertThat(sam.getName()).isEqualTo("Sam Rivera");
        assertThat(sam.getPhone()).isEqualTo("613-555-0188");
        assertThat(sam.getEmail()).isEqualTo("sam@example.com");
        assertThat(sam.getPassword()).isEqualTo("demo");
        assertThat(sam.getAddress()).isEqualTo("1 Main St");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void phoneCanBeLeftBlank(String phone) {
        handler.handle(new UpdateAccountCommand(1L, "Sam", phone));

        assertThat(sam.getPhone()).isNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void aBlankNameIsRefused(String name) {
        assertRefused(new UpdateAccountCommand(1L, name, "555"), "Name is required.");
    }

    @Test
    void aValueAsLongAsItsColumnIsAccepted() {
        handler.handle(new UpdateAccountCommand(1L, LONGEST, LONGEST));

        assertThat(sam.getName()).isEqualTo(LONGEST);
        assertThat(sam.getPhone()).isEqualTo(LONGEST);
    }

    @Test
    void anythingLongerIsRefused() {
        assertRefused(new UpdateAccountCommand(1L, LONGEST + "x", "555"), "Name has to be 255 characters or fewer.");
        assertRefused(new UpdateAccountCommand(1L, "Sam", LONGEST + "x"), "Phone has to be 255 characters or fewer.");
    }

    @Test
    void anUnknownPersonIsRefused() {
        assertRefused(new UpdateAccountCommand(999L, "Sam", "555"), "There is no account to change.");
        assertRefused(new UpdateAccountCommand(null, "Sam", "555"), "There is no account to change.");
    }

    private void assertRefused(UpdateAccountCommand command, String message) {
        assertThatThrownBy(() -> handler.handle(command))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
        verify(personRepository, never()).save(any());
        assertThat(sam.getName()).isEqualTo("Sam");
        assertThat(sam.getPhone()).isEqualTo("555");
    }
}
