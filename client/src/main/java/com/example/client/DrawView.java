package com.example.client;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 畫布(階段 1:只做本機畫圖)。
 * - 畫布固定正方形,座標以 0~1 儲存,之後傳給別台才不會因螢幕不同而錯位
 * - 手指按下/移動/放開 -> 一筆 Stroke
 * - 之後階段 2 會加 listener,把按下/移動/放開事件送給 Server
 */
public class DrawView extends View {

    private final List<Stroke> strokes = new ArrayList<>();
    private Stroke current;                  // 正在畫的那一筆
    private int myColor = Color.RED;         // 之後由 Server 的 welcome 指定
    private String myName = "me";
    private int counter = 0;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public DrawView(Context c, AttributeSet a) {
        super(c, a);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setMe(String name, int color) {
        myName = name;
        myColor = color;
    }

    /** 讓畫布寬高相等(取寬度),不同手機畫面比例才一致 */
    @Override
    protected void onMeasure(int w, int h) {
        super.onMeasure(w, w);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float w = getWidth(), h = getHeight();
        float x = Math.max(0f, Math.min(1f, e.getX() / w));
        float y = Math.max(0f, Math.min(1f, e.getY() / h));

        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                current = new Stroke(myName + "-" + (counter++), myName, myColor);
                current.points.add(new float[]{x, y});
                strokes.add(current);
                break;
            case MotionEvent.ACTION_MOVE:
                if (current != null) current.points.add(new float[]{x, y});
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (current != null) current.points.add(new float[]{x, y});
                current = null;
                break;
        }
        invalidate();       // 要求重畫 -> 觸發 onDraw
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(Color.WHITE);
        float w = getWidth(), h = getHeight();
        for (Stroke s : strokes) {
            paint.setColor(s.color);
            if (s.points.size() == 1) {      // 只點一下:畫成一個點
                float[] p = s.points.get(0);
                canvas.drawPoint(p[0] * w, p[1] * h, paint);
                continue;
            }
            Path path = new Path();
            for (int i = 0; i < s.points.size(); i++) {
                float[] p = s.points.get(i);
                if (i == 0) path.moveTo(p[0] * w, p[1] * h);
                else path.lineTo(p[0] * w, p[1] * h);
            }
            canvas.drawPath(path, paint);
        }
    }
}
