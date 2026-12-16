package com.emili.adaptivekeyboard;
import android.content.Context;
import android.graphics.*;
import android.widget.Button;
/** Theme-colored symbols independent of the phone's emoji font. */
// Framework Button is intentional: this renderer also builds without AppCompat.
@android.annotation.SuppressLint("AppCompatCustomView")
final class KeyButton extends Button {
    private float iconSize;private static Typeface hieroglyphs;
    private boolean shiftOn,capsLock;
    void setShiftState(boolean on,boolean caps){shiftOn=on;capsLock=caps;invalidate();}
    void setIconSize(float dp){iconSize=dp;invalidate();}
    private String symbol;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    KeyButton(Context context,String symbol){super(context);this.symbol=symbol;setText("");}
    void setSymbol(String value){symbol=value;invalidate();}
    boolean isHieroglyph(){return symbol.equals("△")||symbol.codePointAt(0)>=0x13000&&symbol.codePointAt(0)<=0x1345f;}
    boolean isNumberPad(){return symbol.equals("▦");}
    static boolean supports(String value){return value.equals("𓃭")||value.equals("𓇌")||value.equals("←")||value.equals("△")||value.equals("⇧")||value.equals("☺")||value.equals("⌫")||value.equals("↵")||value.equals("𓂀")||value.equals("𓅓")||value.equals("𓆑")||value.equals("★")||value.equals("☆")||value.equals("▦");}
    @Override protected void onDraw(Canvas canvas){
        if(isNumberPad()){
            float gap=Ui.dp(getContext(),3),radius=Ui.dp(getContext(),5);
            float width=(getWidth()-gap)/2,height=(getHeight()-gap)/2;
            paint.setColor(getCurrentTextColor());
            paint.setStyle(Paint.Style.FILL);
            for(int row=0;row<2;row++)for(int col=0;col<2;col++){
                float x=col*(width+gap),y=row*(height+gap);
                canvas.drawRoundRect(x,y,x+width,y+height,radius,radius,paint);
            }
            return;
        }
        float size=iconSize>0?iconSize*getResources().getDisplayMetrics().density:Ui.dp(getContext(),symbol.equals("⌫")||symbol.equals("↵")?28:25);
        canvas.save();canvas.translate((getWidth()-size)/2,(getHeight()-size)/2);canvas.scale(size/24,size/24);
        paint.setColor(getCurrentTextColor());paint.setStrokeWidth(2.2f);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStyle(Paint.Style.STROKE);
        Path p=new Path();
        if(symbol.equals("←")){p.moveTo(21,12);p.lineTo(3,12);p.moveTo(11,4);p.lineTo(3,12);p.lineTo(11,20);canvas.drawPath(p,paint);}
        else if(symbol.equals("△")){paint.setStrokeWidth(2.2f);p.moveTo(12,2);p.lineTo(1,22);p.lineTo(23,22);p.close();canvas.drawPath(p,paint);canvas.drawLine(12,2,15,22,paint);canvas.drawLine(5,16,20,16,paint);}
        else if(symbol.equals("⇧")){if(shiftOn)paint.setStyle(Paint.Style.FILL);float bottom=capsLock?18:21;p.moveTo(12,3);p.lineTo(3,12);p.lineTo(8,12);p.lineTo(8,bottom);p.lineTo(16,bottom);p.lineTo(16,12);p.lineTo(21,12);p.close();canvas.drawPath(p,paint);if(capsLock){paint.setStyle(Paint.Style.STROKE);canvas.drawLine(8,21,16,21,paint);}}
        else if(symbol.equals("☺")){canvas.drawCircle(12,12,9.5f,paint);canvas.drawArc(8,9,16,16,20,140,false,paint);paint.setStyle(Paint.Style.FILL);canvas.drawCircle(8.5f,8.5f,1.2f,paint);canvas.drawCircle(15.5f,8.5f,1.2f,paint);}
        else if(symbol.equals("★")||symbol.equals("☆")){
            paint.setPathEffect(new CornerPathEffect(1.2f));paint.setStrokeWidth(1.7f);if(symbol.equals("★"))paint.setStyle(Paint.Style.FILL_AND_STROKE);
            for(int i=0;i<10;i++){double a=-Math.PI/2+i*Math.PI/5;float r=i%2==0?9.5f:4.8f;float x=12+(float)Math.cos(a)*r,y=12+(float)Math.sin(a)*r;if(i==0)p.moveTo(x,y);else p.lineTo(x,y);}p.close();canvas.drawPath(p,paint);paint.setPathEffect(null);
        }
        else if(symbol.equals("𓃭")||symbol.equals("𓇌")||symbol.equals("𓂀")||symbol.equals("𓅓")||symbol.equals("𓆑")){
            if(hieroglyphs==null)hieroglyphs=Typeface.createFromAsset(getContext().getAssets(),"fonts/NotoSansEgyptianHieroglyphs-Regular.ttf");
            paint.setTypeface(hieroglyphs);paint.setTextSize(100);paint.setStyle(Paint.Style.FILL_AND_STROKE);paint.setStrokeWidth(6);
            Rect bounds=new Rect();paint.getTextBounds(symbol,0,symbol.length(),bounds);float factor=23f/Math.max(bounds.width(),bounds.height());
            canvas.save();canvas.translate(12,12);canvas.scale(symbol.equals("𓂀")?factor:-factor,factor);canvas.drawText(symbol,-bounds.exactCenterX(),-bounds.exactCenterY(),paint);canvas.restore();paint.setTypeface(null);
        }
        else if(symbol.equals("⌫")){p.moveTo(8,4);p.lineTo(22,4);p.lineTo(22,20);p.lineTo(8,20);p.lineTo(1,12);p.close();canvas.drawPath(p,paint);canvas.drawLine(11,8,18,16,paint);canvas.drawLine(18,8,11,16,paint);}
        else{paint.setStrokeWidth(2.8f);p.moveTo(21,4);p.lineTo(21,14);p.lineTo(3,14);p.moveTo(9,8);p.lineTo(3,14);p.lineTo(9,20);canvas.drawPath(p,paint);}
        canvas.restore();
    }
}
