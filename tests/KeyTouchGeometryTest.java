package com.emili.adaptivekeyboard;

public final class KeyTouchGeometryTest {
    private static int checks;
    private static void expect(int expected,float x,float y,float[][] keys){
        checks++;
        if(KeyTouchGeometry.nearest(x,y,keys)!=expected)throw new AssertionError("touch "+x+","+y);
    }
    public static void main(String[] args){
        float[][] keys={{2,3,38,53},{42,3,78,53},{22,59,58,109},{62,59,118,109}};
        expect(0,39,28,keys);expect(1,41,28,keys);expect(0,40,28,keys);
        expect(0,20,54,keys);expect(2,40,57,keys);expect(1,60,54,keys);
        expect(3,63,60,keys); // direct control wins even near another center
        expect(0,0,0,keys);expect(1,80,0,keys);expect(2,0,108,keys);
        expect(-1,1,1,new float[0][4]);expect(-1,0,0,new float[][]{{0,0,0,0}});
        // Every point in all horizontal/vertical gaps selects a valid key.
        for(int y=0;y<112;y++)for(int x=0;x<120;x++){
            int nearest=KeyTouchGeometry.nearest(x,y,keys);checks++;
            if(nearest<0||nearest>=keys.length)throw new AssertionError("dead zone");
        }
        float[][] landscape={{2,3,74,29},{78,3,150,29}};
        expect(0,75,15,landscape);expect(1,77,15,landscape);
        System.out.println("Touch geometry checks passed: "+checks);
    }
}
