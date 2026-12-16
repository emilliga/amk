package com.emili.adaptivekeyboard;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
/** Filled, softly rounded favorite icon for menu labels. */
final class RoundedStarDrawable extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final int size;
    RoundedStarDrawable(Context c,int color){this(c,color,true);}
    RoundedStarDrawable(Context c,int color,boolean filled){size=Ui.dp(c,24);paint.setColor(color);paint.setStyle(filled?Paint.Style.FILL_AND_STROKE:Paint.Style.STROKE);paint.setStrokeWidth(1.7f);paint.setStrokeJoin(Paint.Join.ROUND);paint.setPathEffect(new CornerPathEffect(1.2f));}
    public int getIntrinsicWidth(){return size;}public int getIntrinsicHeight(){return size;}
    public void draw(Canvas canvas){canvas.save();canvas.translate(getBounds().left,getBounds().top);canvas.scale(getBounds().width()/24f,getBounds().height()/24f);Path path=new Path();for(int i=0;i<10;i++){double a=-Math.PI/2+i*Math.PI/5;float r=i%2==0?9.5f:4.8f;float x=12+(float)Math.cos(a)*r,y=12+(float)Math.sin(a)*r;if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}path.close();canvas.drawPath(path,paint);canvas.restore();}
    public void setAlpha(int a){paint.setAlpha(a);invalidateSelf();}public void setColorFilter(ColorFilter f){paint.setColorFilter(f);invalidateSelf();}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
