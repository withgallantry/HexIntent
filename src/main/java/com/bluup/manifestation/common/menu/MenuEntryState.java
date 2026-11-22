package com.bluup.manifestation.common.menu;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

public final class MenuEntryState {
    public static final int MAX_TEXT_CHARS = 500;
    public static final int MAX_SELECTION = 128;

    private final MenuEntry.Kind kind;
    private final String text;
    private final double number;
    private final boolean checked;
    private final int index;
    private final List<Integer> selection;
    private final Component label;

    private MenuEntryState(
        MenuEntry.Kind kind,
        String text,
        double number,
        boolean checked,
        int index,
        List<Integer> selection,
        Component label
    ) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.text = text;
        this.number = number;
        this.checked = checked;
        this.index = index;
        this.selection = List.copyOf(selection);
        this.label = label;
    }

    public static MenuEntryState text(MenuEntry.Kind kind, String text) {
        return new MenuEntryState(kind, clipText(text), 0.0, false, 0, List.of(), Component.empty());
    }

    public static MenuEntryState slider(double value) {
        return new MenuEntryState(MenuEntry.Kind.SLIDER, "", value, false, 0, List.of(), Component.empty());
    }

    public static MenuEntryState checkbox(boolean checked) {
        return new MenuEntryState(MenuEntry.Kind.CHECKBOX, "", 0.0, checked, 0, List.of(), Component.empty());
    }

    public static MenuEntryState dropdown(int selected) {
        return new MenuEntryState(MenuEntry.Kind.DROPDOWN, "", 0.0, false, selected, List.of(), Component.empty());
    }

    public static MenuEntryState selectList(List<Integer> selected) {
        return new MenuEntryState(MenuEntry.Kind.SELECT_LIST, "", 0.0, false, 0, normalizeSelection(selected), Component.empty());
    }

    public static MenuEntryState label(MenuEntry.Kind kind, Component label) {
        return new MenuEntryState(kind, "", 0.0, false, 0, List.of(), Objects.requireNonNull(label, "label"));
    }

    public static MenuEntryState initial(MenuEntry entry) {
        return switch (entry.kind()) {
            case INPUT -> text(MenuEntry.Kind.INPUT, "");
            case NUMERIC_INPUT -> text(
                MenuEntry.Kind.NUMERIC_INPUT,
                entry.numericHasCurrent() ? formatNumber(entry.numericCurrent()) : ""
            );
            case SLIDER -> slider(entry.sliderCurrent());
            case CHECKBOX -> checkbox(entry.checkboxChecked());
            case DROPDOWN -> dropdown(entry.dropdownSelected());
            case SELECT_LIST -> selectList(List.of());
            case BUTTON, SECTION -> label(entry.kind(), entry.label());
        };
    }

    public MenuEntryState sanitizedFor(MenuEntry entry) {
        if (entry.kind() != kind) {
            return initial(entry);
        }
        return switch (kind) {
            case SLIDER -> {
                if (!Double.isFinite(number)) {
                    yield slider(entry.sliderCurrent());
                }
                double lo = Math.min(entry.sliderMin(), entry.sliderMax());
                double hi = Math.max(entry.sliderMin(), entry.sliderMax());
                yield slider(Math.max(lo, Math.min(hi, number)));
            }
            case DROPDOWN -> {
                int count = entry.dropdownOptions().size();
                yield dropdown(count == 0 ? 0 : Math.max(0, Math.min(index, count - 1)));
            }
            case SELECT_LIST -> {
                int count = entry.selectOptions().size();
                List<Integer> kept = new ArrayList<>();
                for (int i : selection) {
                    if (i >= 0 && i < count) {
                        kept.add(i);
                    }
                }
                if (!entry.selectMulti() && kept.size() > 1) {
                    kept = List.of(kept.get(0));
                }
                yield selectList(kept);
            }
            default -> this;
        };
    }

    public MenuEntry.Kind kind() {
        return kind;
    }

    public String text() {
        return text;
    }

    public double number() {
        return number;
    }

    public boolean checked() {
        return checked;
    }

    public int index() {
        return index;
    }

    public List<Integer> selection() {
        return selection;
    }

    public Component label() {
        return label;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(kind);
        switch (kind) {
            case INPUT, NUMERIC_INPUT -> buf.writeUtf(text, MAX_TEXT_CHARS);
            case SLIDER -> buf.writeDouble(number);
            case CHECKBOX -> buf.writeBoolean(checked);
            case DROPDOWN -> buf.writeVarInt(index);
            case SELECT_LIST -> {
                buf.writeVarInt(selection.size());
                for (int i : selection) {
                    buf.writeVarInt(i);
                }
            }
            case BUTTON, SECTION -> buf.writeComponent(label);
        }
    }

    public static MenuEntryState read(FriendlyByteBuf buf) {
        MenuEntry.Kind kind = buf.readEnum(MenuEntry.Kind.class);
        return switch (kind) {
            case INPUT, NUMERIC_INPUT -> text(kind, buf.readUtf(MAX_TEXT_CHARS));
            case SLIDER -> slider(buf.readDouble());
            case CHECKBOX -> checkbox(buf.readBoolean());
            case DROPDOWN -> dropdown(buf.readVarInt());
            case SELECT_LIST -> {
                int n = buf.readVarInt();
                if (n < 0 || n > MAX_SELECTION) {
                    throw new IllegalArgumentException("MenuEntryState: selection size " + n + " out of range");
                }
                List<Integer> selected = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    selected.add(buf.readVarInt());
                }
                yield selectList(selected);
            }
            case BUTTON, SECTION -> label(kind, buf.readComponent());
        };
    }

    public static String formatNumber(double value) {
        if (Math.abs(value - Math.rint(value)) < 1.0e-6) {
            return Integer.toString((int) Math.rint(value));
        }
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    public static String formatNumberPrecise(double value) {
        if (Math.abs(value - Math.rint(value)) < 1.0e-9 && Math.abs(value) < 1.0e15) {
            return Long.toString((long) Math.rint(value));
        }
        return Double.toString(value);
    }

    private static String clipText(String text) {
        if (text == null) {
            return "";
        }
        return text.length() > MAX_TEXT_CHARS ? text.substring(0, MAX_TEXT_CHARS) : text;
    }

    private static List<Integer> normalizeSelection(List<Integer> selected) {
        TreeSet<Integer> sorted = new TreeSet<>();
        for (Integer i : selected) {
            if (i != null && sorted.size() < MAX_SELECTION) {
                sorted.add(i);
            }
        }
        return new ArrayList<>(sorted);
    }
}
