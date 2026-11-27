package playground.contact.api;

import jakarta.validation.MessageInterpolator;
import jakarta.validation.ValidationException;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.metadata.ConstraintDescriptor;
import playground.contact.application.ContactSubmission;

import java.lang.reflect.RecordComponent;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

record ContactSchema(Map<String, List<Rule>> fields) {
    static ContactSchema from(ValidatorFactory validation) {
        var constraints = validation.getValidator().getConstraintsForClass(ContactSubmission.class);
        if (constraints.hasConstraints()) {
            throw new IllegalStateException("The contact schema supports only property constraints");
        }

        Map<String, List<Rule>> fields = new LinkedHashMap<>();
        for (RecordComponent field : ContactSubmission.class.getRecordComponents()) {
            var property = constraints.getConstraintsForProperty(field.getName());
            List<Rule> rules = property == null ? List.of() : property.getConstraintDescriptors().stream()
                    .map(constraint -> toRule(constraint, validation.getMessageInterpolator()))
                    .sorted(Comparator.comparing(Rule::getKind))
                    .toList();
            fields.put(field.getName(), rules);
        }
        return new ContactSchema(fields);
    }

    private static Rule toRule(ConstraintDescriptor<?> constraint, MessageInterpolator interpolator) {
        String message = interpolator.interpolate(constraint.getMessageTemplate(), new MessageContext(constraint));
        return switch (constraint.getAnnotation()) {
            case NotBlank ignored -> new NotBlankRule(message);
            case Size size -> new SizeRule(size.min(), size.max(), message);
            case Pattern pattern when pattern.flags().length == 0 -> new PatternRule(pattern.regexp(), message);
            default -> throw new IllegalStateException("Unsupported contact constraint " + constraint.getAnnotation());
        };
    }

    sealed interface Rule permits NotBlankRule, SizeRule, PatternRule {
        String getKind();
    }

    record NotBlankRule(String message) implements Rule {
        @Override
        public String getKind() {
            return "notBlank";
        }
    }

    record SizeRule(int min, int max, String message) implements Rule {
        @Override
        public String getKind() {
            return "size";
        }
    }

    record PatternRule(String regexp, String message) implements Rule {
        @Override
        public String getKind() {
            return "pattern";
        }
    }

    private record MessageContext(ConstraintDescriptor<?> getConstraintDescriptor)
            implements MessageInterpolator.Context {
        @Override
        public Object getValidatedValue() {
            return null;
        }

        @Override
        public <T> T unwrap(Class<T> type) {
            if (type.isInstance(this)) {
                return type.cast(this);
            }
            throw new ValidationException("Unsupported interpolation context " + type.getName());
        }
    }
}
