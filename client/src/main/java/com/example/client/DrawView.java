package com.example.client;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 畫布(階段 2:本機畫圖 + 對外送出事件 + 套用別人的線條)。
 * 所有方法都要在 UI thread 呼叫。
 */
public class DrawView extends View {

    /** 手指事件 -> 通知外面(PaintActivity 會把它轉成 JSON 送給 Server) */
    public interface Listener {
        void onDraw(String strokeId, String phase, float x, float y);   // phase: down / move / up
    }

    private final List<Stroke> strokes = new ArrayList<>();
    private final Map<String, Stroke> byId = new HashMap<>();
    private Stroke current;
    private Listener listener;

    private boolean ready = false;           // 收到 welcome 之前不能畫
    private String myId = "";
    private int myColor = Color.RED;
    private int counter = 0;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public DrawView(Context c, AttributeSet a) {
        super(c, a);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    /** welcome 之後呼叫:知道自己的編號與顏色才開始能畫 */
    public void setMe(String userId, int color) {
        myId = userId;
        myColor = color;
        ready = true;
    }

    /** 載入 Server 傳來的快照(加入時畫布上已有的線) */
    public void loadSnapshot(JSONArray arr) throws JSONException {
        strokes.clear();
        byId.clear();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            Stroke s = new Stroke(o.getString("id"), o.getString("owner"), o.getInt("color"));
            JSONArray pts = o.getJSONArray("points");
            for (int j = 0; j < pts.length(); j++) {
                JSONArray p = pts.getJSONArray(j);
                s.points.add(new float[]{(float) p.getDouble(0), (float) p.getDouble(1)});
            }
            strokes.add(s);
            byId.put(s.id, s);
        }
        invalidate();
    }

    /** 套用別人的一個畫圖事件 */
    public void applyRemote(String id, String owner, int color, String phase, float x, float y) {
        Stroke s;
        if ("down".equals(phase)) {
            s = new Stroke(id, owner, color);
            strokes.add(s);
            byId.put(id, s);
        } else {
            s = byId.get(id);
            if (s == null) return;
        }
        s.points.add(new float[]{x, y});
        invalidate();
    }

    /** 某位使用者離開:刪掉他畫的所有線 */
    public void removeOwner(String owner) {
        for (int i = strokes.size() - 1; i >= 0; i--) {
            Stroke s = strokes.get(i);
            if (s.owner.equals(owner)) {
                strokes.remove(i);
                byId.remove(s.id);
            }
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        super.onMeasure(w, w);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!ready) return true;
        float w = getWidth(), h = getHeight();
        float x = Math.max(0f, Math.min(1f, e.getX() / w));
        float y = Math.max(0f, Math.min(1f, e.getY() / h));

        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                current = new Stroke(myId + "-" + (counter++), myId, myColor);
                current.points.add(new float[]{x, y});
                strokes.add(current);
                byId.put(current.id, current);
                if (listener != null) listener.onDraw(current.id, "down", x, y);
                break;
            case MotionEvent.ACTION_MOVE:
                if (current != null) {
                    current.points.add(new float[]{x, y});
                    if (listener != null) listener.onDraw(current.id, "move", x, y);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (current != null) {
                    current.points.add(new float[]{x, y});
                    if (listener != null) listener.onDraw(current.id, "up", x, y);
                }
                current = null;
                break;
        }
        invalidate();
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(Color.WHITE);
        float w = getWidth(), h = getHeight();
        for (Stroke s : strokes) {
            paint.setColor(s.color);
            if (s.points.size() == 1) {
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
