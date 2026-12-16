package com.emili.adaptivekeyboard;

/**
 * Built-in palettes added in P6 item 11 and the WCAG contrast rule they must meet.
 * Pure (no Android types) so tests/KeyboardFeaturesTest.java checks the shipped values.
 * Palettes are {background, letters, keys}. Letters are drawn on the keys and, as strip text,
 * on the background; the meanings and etymology hieroglyphs are drawn in the key colour on the background.
 */
final class PaletteContrast {
    /** Mars: rust background, pale ochre letters, deep oxide keys. */
    static final int[] MARS={0xffa9502a,0xffffe9c7,0xff2a0e07};
    /** Monaco (owner, 28 Nov 2026): two dark blues for background and keys, light gold letters. */
    static final int[] MONACO={0xff0b1a33,0xfff2d58c,0xff1f3b6b};
    /** Monaco before 28 Nov 2026, replaced in existing palette libraries. */
    static final int[] MONACO_V1={0xffce1126,0xffffffff,0xff071a33};
    /** Petra: the rose-red sandstone of the Jordanian city, deep rock keys, sand-cream letters. */
    static final int[] PETRA={0xff9a4637,0xfffff0e3,0xff4f1c14};
    /** WCAG AA: 4.5:1 for text, 3:1 for icons. */
    static final double TEXT=4.5, ICON=3.0;

    static double luminance(int color){
        double r=channel((color>>16)&255),g=channel((color>>8)&255),b=channel(color&255);
        return 0.2126*r+0.7152*g+0.0722*b;
    }
    private static double channel(int value){double c=value/255.0;return c<=0.03928?c/12.92:Math.pow((c+0.055)/1.055,2.4);}
    static double ratio(int a,int b){
        double x=luminance(a),y=luminance(b);
        return (Math.max(x,y)+0.05)/(Math.min(x,y)+0.05);
    }
    /**
     * Hieroglyph icons (owl, eye, lion, feathers, pyramid, speaker) use the key colour when it stands out
     * from the background (3:1), else the letter colour: two close dark blues (Monaco) would hide them.
     */
    static int iconColor(int background,int key,int letters){return ratio(key,background)>=ICON?key:letters;}
    /** Letters on the keys and strip text pass as text; icons on the background pass as icons. */
    static boolean readable(int[] palette){return ratio(palette[1],palette[2])>=TEXT&&ratio(palette[1],palette[0])>=TEXT&&ratio(iconColor(palette[0],palette[2],palette[1]),palette[0])>=ICON;}
}
