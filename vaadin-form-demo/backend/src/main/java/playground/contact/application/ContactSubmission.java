package playground.contact.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record ContactSubmission(
        @NotBlank(message = "Enter a full name.")
        @Size(max = 120, message = "Use {max} characters or fewer.")
        String fullName,

        @NotBlank(message = "Enter an email address.")
        @Pattern(regexp = EMAIL_PATTERN, message = "Enter a valid email address.")
        @Size(max = 254, message = "Use {max} characters or fewer.")
        String email,

        @Size(max = 2000, message = "Use {max} characters or fewer.")
        String notes,

        @Valid ContactDetails details,

        @Size(max = MAX_PHONES, message = "Add at most {max} phone numbers.")
        List<@NotNull @Valid PhoneNumber> phones,

        @Valid Preferences preferences,

        Map<ReferenceKind, @NotBlank(message = "Enter a reference value.")
                @Size(max = 80, message = "Use {max} characters or fewer.") String> references
) {
    public static final int MAX_PHONES = 4;

    static ContactSubmission blankDraft() {
        return new ContactSubmission("", "", "", null, List.of(),
                new Preferences(Channel.EMAIL, ContactWindow.ANYTIME, false, null, null, List.of()),
                Map.of(ReferenceKind.CRM_ID, "", ReferenceKind.MEMBER_ID, ""));
    }
    private static final String DOMAIN_LABEL = "[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?";
    private static final String EMAIL_PATTERN =
            "[a-zA-Z0-9.!#$%&'*+/=?^_~-]+@" + DOMAIN_LABEL + "(?:\\." + DOMAIN_LABEL + ")+";

    public record ContactDetails(
            @Size(max = 120, message = "Use {max} characters or fewer.")
            String organization,

            @NotNull(message = "Enter a mailing address.")
            @Valid MailingAddress mailingAddress
    ) {
    }

    public record MailingAddress(
            @NotBlank(message = "Enter a street address.")
            @Size(max = 160, message = "Use {max} characters or fewer.")
            String street,

            @NotBlank(message = "Enter a city.")
            @Size(max = 100, message = "Use {max} characters or fewer.")
            String city,

            @NotBlank(message = "Enter a postal code.")
            @Size(max = 20, message = "Use {max} characters or fewer.")
            String postalCode
    ) {
    }

    public record PhoneNumber(
            @NotNull(message = "Choose a phone type.") PhoneType type,
            @NotBlank(message = "Enter a phone number.")
            @Pattern(regexp = "[+]?[0-9][0-9 ()-]{4,22}", message = "Enter a valid phone number.") String number
    ) {
    }

    public record Preferences(
            @NotNull(message = "Choose a preferred channel.") Channel preferredChannel,
            @NotNull(message = "Choose a contact window.") ContactWindow contactWindow,
            Boolean emailUpdates,
            LocalDate followUpDate,
            @Min(value = 1, message = "Use a priority of at least {value}.")
            @Max(value = 5, message = "Use a priority of at most {value}.") Integer priority,
            @Size(max = 3, message = "Choose at most {max} interests.") List<@NotNull Interest> interests
    ) {
    }

    public enum PhoneType { MOBILE, WORK, HOME }
    public enum Channel { EMAIL, PHONE, MAIL }
    public enum ContactWindow { ANYTIME, MORNING, EVENING }
    public enum Interest { NEWS, EVENTS, PRODUCT_UPDATES }
    public enum ReferenceKind { CRM_ID, MEMBER_ID }
}
