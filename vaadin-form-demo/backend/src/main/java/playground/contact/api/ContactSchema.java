package playground.contact.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.MessageInterpolator;
import jakarta.validation.ValidationException;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.metadata.ElementDescriptor;
import jakarta.validation.metadata.ConstraintDescriptor;
import playground.contact.application.ContactSubmission;

import java.lang.reflect.RecordComponent;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

record ContactSchema(Map<String, List<Rule>> fields) {
    static ContactSchema from(ValidatorFactory validation) {
        Map<String, List<Rule>> fields = new LinkedHashMap<>();
        collectFields(ContactSubmission.class, "", validation.getValidator(), validation.getMessageInterpolator(), fields);
        return new ContactSchema(fields);
    }

    private static void collectFields(Class<?> type, String prefix, Validator validator,
                                      MessageInterpolator interpolator, Map<String, List<Rule>> fields) {
        var constraints = validator.getConstraintsForClass(type);
        if (constraints.hasConstraints()) {
            throw new IllegalStateException("The contact schema supports only property constraints");
        }

        for (RecordComponent field : type.getRecordComponents()) {
            String path = prefix + field.getName();
            var property = constraints.getConstraintsForProperty(field.getName());
            if (property == null) {
                fields.put(path, List.of());
                continue;
            }
            var rules = rulesFor(property, interpolator);
            if (!property.isCascaded() || !rules.isEmpty()) fields.put(path, rules);
            if (property.isCascaded()) collectFields(field.getType(), path + ".", validator, interpolator, fields);

            for (var element : property.getConstrainedContainerElementTypes()) {
                String elementPath;
                if (element.getContainerClass() == List.class) {
                    elementPath = path + "[]";
                } else if (element.getContainerClass() == Map.class && element.getTypeArgumentIndex() == 1) {
                    elementPath = path + ".*";
                } else {
                    throw new IllegalStateException("Unsupported contact container constraints at " + path);
                }
                fields.put(elementPath, rulesFor(element, interpolator));
                if (element.isCascaded()) {
                    collectFields(element.getElementClass(), elementPath + ".", validator, interpolator, fields);
                }
            }
        }
    }

    private static List<Rule> rulesFor(ElementDescriptor element, MessageInterpolator interpolator) {
        return element.getConstraintDescriptors().stream()
                .map(constraint -> toRule(constraint, interpolator))
                .sorted(Comparator.comparing(Rule::getKind))
                .toList();
    }

    private static Rule toRule(ConstraintDescriptor<?> constraint, MessageInterpolator interpolator) {
        String message = interpolator.interpolate(constraint.getMessageTemplate(), new MessageContext(constraint));
        return switch (constraint.getAnnotation()) {
            case NotBlank ignored -> new NotBlankRule(message);
            case NotNull ignored -> new NotNullRule(message);
            case Min min -> new BoundRule("min", min.value(), message);
            case Max max -> new BoundRule("max", max.value(), message);
            case Size size -> new SizeRule(size.min(), size.max(), message);
            case Pattern pattern when pattern.flags().length == 0 -> new PatternRule(pattern.regexp(), message);
            default -> throw new IllegalStateException("Unsupported contact constraint " + constraint.getAnnotation());
        };
    }

    @Schema(oneOf = {NotBlankRule.class, NotNullRule.class, SizeRule.class, PatternRule.class, BoundRule.class})
    sealed interface Rule permits NotBlankRule, NotNullRule, SizeRule, PatternRule, BoundRule {
        String getKind();
    }

    record NotBlankRule(String message) implements Rule {
        @Override
        @Schema(allowableValues = "notBlank")
        public String getKind() {
            return "notBlank";
        }
    }

    record NotNullRule(String message) implements Rule {
        @Override
        @Schema(allowableValues = "notNull")
        public String getKind() {
            return "notNull";
        }
    }

    record SizeRule(int min, int max, String message) implements Rule {
        @Override
        @Schema(allowableValues = "size")
        public String getKind() {
            return "size";
        }
    }

    record BoundRule(String kind, long value, String message) implements Rule {
        @Override
        @Schema(allowableValues = {"min", "max"})
        public String getKind() {
            return kind;
        }
    }

    record PatternRule(String regexp, String message) implements Rule {
        @Override
        @Schema(allowableValues = "pattern")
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
