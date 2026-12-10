package ca.carletonu.cqrs.commands;

/**
 * A person changing their own details. Name and phone are all that can change,
 * so they are all this carries.
 */
public record UpdateAccountCommand(
        Long personId,
        String name,
        String phone
) {
}
