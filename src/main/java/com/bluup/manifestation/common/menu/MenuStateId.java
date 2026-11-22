package com.bluup.manifestation.common.menu;

import java.util.Objects;

public final class MenuStateId {
    public enum Kind {
        NUMBER,
        STRING
    }

    private static final double NUMBER_PRECISION = 10_000.0;

    private final Kind kind;
    private final double number;
    private final String string;

    private MenuStateId(Kind kind, double number, String string) {
        this.kind = kind;
        this.number = number;
        this.string = string;
    }

    public static MenuStateId ofIndex(int index) {
        return ofNumber(index);
    }

    public static MenuStateId ofNumber(double value) {
        double canonical = Math.rint(value * NUMBER_PRECISION) / NUMBER_PRECISION;
        if (canonical == 0.0) {
            canonical = 0.0;
        }
        return new MenuStateId(Kind.NUMBER, canonical, "");
    }

    public static MenuStateId ofString(String value) {
        return new MenuStateId(Kind.STRING, 0.0, Objects.requireNonNull(value, "value"));
    }

    public Kind kind() {
        return kind;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof MenuStateId other) || other.kind != kind) {
            return false;
        }
        return kind == Kind.NUMBER
            ? Double.compare(number, other.number) == 0
            : string.equals(other.string);
    }

    @Override
    public int hashCode() {
        return kind == Kind.NUMBER
            ? 31 * kind.hashCode() + Double.hashCode(number)
            : 31 * kind.hashCode() + string.hashCode();
    }

    @Override
    public String toString() {
        if (kind == Kind.STRING) {
            return "\"" + string + "\"";
        }
        if (number == Math.rint(number) && Math.abs(number) < 1.0e15) {
            return Long.toString((long) number);
        }
        return Double.toString(number);
    }
}
