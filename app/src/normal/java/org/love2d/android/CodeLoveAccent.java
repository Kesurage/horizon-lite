package org.love2d.android;

/** Named accent colors, independent of the light/dark theme and syntax colors. */
enum CodeLoveAccent {
    PURPLE("purple", R.string.cl_accent_purple, 0xFFA78BFA, 0xFF7751BC),
    BLUE("blue", R.string.cl_accent_blue, 0xFF80B4FF, 0xFF2459A8),
    GREEN("green", R.string.cl_accent_green, 0xFF65D99A, 0xFF187647),
    TEAL("teal", R.string.cl_accent_teal, 0xFF58D7C9, 0xFF0F766E),
    ORANGE("orange", R.string.cl_accent_orange, 0xFFFFB36F, 0xFFA44C0B),
    PINK("pink", R.string.cl_accent_pink, 0xFFF2A0C9, 0xFFA83269);

    final String id;
    final int label;
    private final int darkColor;
    private final int lightColor;

    CodeLoveAccent(String id, int label, int darkColor, int lightColor) {
        this.id = id;
        this.label = label;
        this.darkColor = darkColor;
        this.lightColor = lightColor;
    }

    static CodeLoveAccent fromId(String id) {
        for (CodeLoveAccent accent : values()) {
            if (accent.id.equals(id)) return accent;
        }
        return PURPLE;
    }

    int color(boolean light) {
        return light ? lightColor : darkColor;
    }

    int matchedText(boolean light) {
        return this == PURPLE ? (light ? 0xFF6E47B9 : 0xFFC4A5FF) : color(light);
    }

    int selection(boolean light) {
        return (color(light) & 0x00FFFFFF) | (light ? 0x44000000 : 0x66000000);
    }

    int completionBackground(boolean light) {
        if (this == PURPLE) return light ? 0xFFECE4FA : 0xFF33274D;
        return blend(light ? 0xFFFFFFFF : 0xFF0A0A0E, color(light), light ? 16 : 20);
    }

    /** Tonal action colors, separate from solid checkbox and selection colors. */
    static int actionBackground(boolean light, int accent) {
        return blend(light ? 0xFFFFFFFF : 0xFF151822, accent, light ? 12 : 20);
    }

    static int actionText(boolean light, int accent) {
        return light ? blend(accent, 0xFF000000, 15) : accent;
    }

    int pressedBackground(boolean light) {
        if (this == PURPLE) return light ? 0xFFE4D8FA : 0xFF332848;
        return blend(light ? 0xFFFFFFFF : 0xFF0A0A0E, color(light), light ? 23 : 25);
    }

    int ripple(boolean light) {
        return (matchedText(light) & 0x00FFFFFF) | (light ? 0x44000000 : 0x66000000);
    }

    private static int blend(int background, int foreground, int percent) {
        int red = (((background >> 16) & 255) * (100 - percent)
            + ((foreground >> 16) & 255) * percent) / 100;
        int green = (((background >> 8) & 255) * (100 - percent)
            + ((foreground >> 8) & 255) * percent) / 100;
        int blue = ((background & 255) * (100 - percent) + (foreground & 255) * percent) / 100;
        return 0xFF000000 | (red << 16) | (green << 8) | blue;
    }
}
