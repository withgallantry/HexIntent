package com.bluup.manifestation.client.menu.ui;

import com.bluup.manifestation.common.menu.MenuPayload;
import net.minecraft.util.Mth;

public record MenuPalette(
    int ink,
    int inkDeep,
    int surface,
    int surfaceHi,
    int field,
    int action,
    int actionHi,
    int accent,
    int accentSoft,
    int glow,
    int text,
    int textMuted,
    int textBright
) {

    public static final MenuPalette RITUAL = new MenuPalette(
        0x171028, 0x0D0818,
        0x2A1D48, 0x3E2B6B,
        0x0C0817,
        0x3F2774, 0x6342AE,
        0xC6A8FF, 0x6F55B0,
        0x9466FF,
        0xECE4FF, 0xA393C9, 0xFFFFFF
    );

    public static final MenuPalette SCHOLAR = new MenuPalette(
        0x0E1B28, 0x07111A,
        0x16334A, 0x1E4A66,
        0x07101A,
        0x16465F, 0x266C90,
        0x93E8FF, 0x3B84A6,
        0x46C3F5,
        0xE0F6FF, 0x88B2C5, 0xFFFFFF
    );

    static MenuPalette of(MenuPayload.Theme theme) {
        return theme == MenuPayload.Theme.SCHOLAR ? SCHOLAR : RITUAL;
    }

    public static int a(int rgb, float alpha) {
        int alphaByte = Mth.clamp(Math.round(alpha * 255.0f), 0, 255);
        return (alphaByte << 24) | (rgb & 0xFFFFFF);
    }

    public static int mix(int from, int to, float t) {
        t = Mth.clamp(t, 0.0f, 1.0f);
        int a = Math.round(Mth.lerp(t, (from >>> 24) & 0xFF, (to >>> 24) & 0xFF));
        int r = Math.round(Mth.lerp(t, (from >>> 16) & 0xFF, (to >>> 16) & 0xFF));
        int g = Math.round(Mth.lerp(t, (from >>> 8) & 0xFF, (to >>> 8) & 0xFF));
        int b = Math.round(Mth.lerp(t, from & 0xFF, to & 0xFF));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
