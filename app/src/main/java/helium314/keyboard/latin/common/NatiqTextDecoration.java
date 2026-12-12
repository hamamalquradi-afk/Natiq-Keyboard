// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.common;

/** Local, deterministic Unicode decoration. The caller always keeps the original text. */
public final class NatiqTextDecoration {
    private NatiqTextDecoration() {}

    public enum Style {
        ORIGINAL, SANS_BOLD, MONOSPACE, SPARKLE, ORNAMENT
    }

    public static String apply(final String source, final Style style) {
        if (source.isEmpty() || style == Style.ORIGINAL) return source;
        switch (style) {
            case SPARKLE: return "✦ " + source + " ✦";
            case ORNAMENT: return "❖ " + source + " ❖";
            case SANS_BOLD: return styleLatinLetters(source, 0x1D5D4, 0x1D5EE);
            case MONOSPACE: return styleLatinLetters(source, 0x1D670, 0x1D68A);
            default: throw new AssertionError(style);
        }
    }

    private static String styleLatinLetters(final String source, final int upper, final int lower) {
        final StringBuilder result = new StringBuilder(source.length());
        for (int i = 0; i < source.length(); ) {
            final int cp = source.codePointAt(i);
            i += Character.charCount(cp);
            // Do not replace a decomposed Latin letter with a symbol that might misrender its mark.
            final int nextKind = i < source.length() ? Character.getType(source.codePointAt(i)) : -1;
            final boolean marked = nextKind == Character.NON_SPACING_MARK
                || nextKind == Character.COMBINING_SPACING_MARK || nextKind == Character.ENCLOSING_MARK;
            if (!marked && cp >= 'A' && cp <= 'Z') result.appendCodePoint(upper + cp - 'A');
            else if (!marked && cp >= 'a' && cp <= 'z') result.appendCodePoint(lower + cp - 'a');
            else result.appendCodePoint(cp);
        }
        return result.toString();
    }
}
