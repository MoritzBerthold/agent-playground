package playground.contact.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ContactSubmission(
        @NotBlank(message = "Enter a full name.")
        @Size(max = 120, message = "Use {max} characters or fewer.")
        String fullName,

        @NotBlank(message = "Enter an email address.")
        @Pattern(regexp = EMAIL_PATTERN, message = "Enter a valid email address.")
        @Size(max = 254, message = "Use {max} characters or fewer.")
        String email,

        @Size(max = 2000, message = "Use {max} characters or fewer.")
        String notes
) {
    private static final String DOMAIN_LABEL = "[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?";
    private static final String EMAIL_PATTERN =
            "[a-zA-Z0-9.!#$%&'*+/=?^_~-]+@" + DOMAIN_LABEL + "(?:\\." + DOMAIN_LABEL + ")+";
}
