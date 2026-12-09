package top.skyeyefast.mchjong.engine;

import java.util.List;

/** Values use option IDs, decimal integers or the literals true and false. */
public record CalculatorField(String id, Type type, List<String> options, int min, int max, String defaultValue) {
    public enum Type { TOGGLE, CHOICE, COUNT }

    public CalculatorField { options = List.copyOf(options); }

    String normalize(String value) {
        if (value == null) return defaultValue;
        return switch (type) {
            case TOGGLE -> value.equals("true") || value.equals("false") ? value : defaultValue;
            case CHOICE -> options.contains(value) ? value : defaultValue;
            case COUNT -> {
                try { yield Long.toString(Math.max(min, Math.min(max, Long.parseLong(value)))); }
                catch (NumberFormatException ignored) { yield defaultValue; }
            }
        };
    }
}
