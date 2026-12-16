package com.emili.adaptivekeyboard;
/** Reported insets plus a fallback for edge-to-edge OEM keyboard controls. */
public final class NavigationSpace {
    public static int bottom(int base,int reported,int fallback){return base+Math.max(Math.max(0,reported),fallback);}
}
