// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.common;

import static helium314.keyboard.latin.common.NatiqTextDecoration.Style.*;
import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class NatiqTextDecorationTest {
    @Test public void originalAndEmptyTextAreUnchanged() {
        assertEquals("نَاطِق\nNATIQ", NatiqTextDecoration.apply("نَاطِق\nNATIQ", ORIGINAL));
        for (NatiqTextDecoration.Style style : values()) assertEquals("", NatiqTextDecoration.apply("", style));
    }

    @Test public void latinMappingsCoverBothAlphabetEndpoints() {
        assertEquals("𝗔𝗭𝗮𝘇", NatiqTextDecoration.apply("AZaz", SANS_BOLD));
        assertEquals("𝙰𝚉𝚊𝚣", NatiqTextDecoration.apply("AZaz", MONOSPACE));
    }

    @Test public void mixedScriptPreservesArabicEmojiDigitsAndLineBreaks() {
        assertEquals("عَرَبِيّ 𝗔\n١٢3 👨‍👩‍👧‍👦", NatiqTextDecoration.apply("عَرَبِيّ A\n١٢3 👨‍👩‍👧‍👦", SANS_BOLD));
    }

    @Test public void preservesAccentsAndCombiningSequences() {
        assertEquals("A\u0301 É 𝚡", NatiqTextDecoration.apply("A\u0301 É x", MONOSPACE));
    }

    @Test public void ornamentDoesNotInterfereWithArabicJoiningOrMixedDirection() {
        String name = "عَبْدالسلام (NATIQ)";
        assertEquals("✦ " + name + " ✦", NatiqTextDecoration.apply(name, SPARKLE));
        assertEquals("❖ " + name + " ❖", NatiqTextDecoration.apply(name, ORNAMENT));
    }

    private static NatiqTextDecoration.Style[] values() {
        return NatiqTextDecoration.Style.values();
    }
}
