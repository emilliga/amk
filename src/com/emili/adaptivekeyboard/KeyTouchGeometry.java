package com.emili.adaptivekeyboard;

/** Deterministic nearest-center selection, using current laid-out key bounds. */
final class KeyTouchGeometry {
    static int nearest(float x,float y,float[][] bounds){
        int best=-1; double distance=Double.POSITIVE_INFINITY;
        for(int i=0;i<bounds.length;i++){
            float[] b=bounds[i];
            if(b[2]<=b[0]||b[3]<=b[1])continue;
            // Never override a direct hit, including a control key.
            if(x>=b[0]&&x<b[2]&&y>=b[1]&&y<b[3])return i;
            double dx=x-(b[0]+b[2])/2,dy=y-(b[1]+b[3])/2;
            double d=dx*dx+dy*dy;
            if(d<distance){distance=d;best=i;}
        }
        return best;
    }
}
