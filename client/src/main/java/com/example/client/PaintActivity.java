package com.example.client;

import android.os.Bundle;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Client 第二頁(階段 0 骨架)。
 * 目前只負責:進來才連線、送名稱、顯示收到的訊息、Leave、連不上或 Server 關閉時回第一頁。
 * 之後階段會在這裡加上畫布、工具列(筆/橡皮擦/撤銷/清除)、通知欄。
 */
public class PaintActivity extends AppCompatActivity {

    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_IP = "ip";
    public static final String EXTRA_PORT = "port";

    private static final int CONNECT_TIMEOUT_MS = 5000;

    private TextView tvLog;
    private DrawView drawView;
    private TextView tvNotice;
    // 單一執行緒依序送出,既不會卡主執行緒,順序也不會亂
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
    private ScrollView scrollView;

    private volatile Socket socket;
    private volatile PrintWriter out;
    private volatile boolean leaving = false;     // 是自己主動離開時,連線中斷就不要再報錯

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_paint);

        TextView tvTitle = findViewById(R.id.tvTitle);
        tvLog = findViewById(R.id.tvLog);
        scrollView = findViewById(R.id.scrollView);
        Button btnLeave = findViewById(R.id.btnLeave);

        String name = getIntent().getStringExtra(EXTRA_NAME);
        String ip = getIntent().getStringExtra(EXTRA_IP);
        int port = getIntent().getIntExtra(EXTRA_PORT, 0);

        drawView = findViewById(R.id.drawView);
        tvNotice = findViewById(R.id.tvNotice);
        drawView.setListener(new DrawView.Listener() {
            @Override
            public void onDraw(String id, String phase, float x, float y) {
                try {
                    send(new JSONObject().put("type", "draw").put("id", id)
                            .put("phase", phase).put("x", x).put("y", y));
                } catch (JSONException ignored) {
                }
            }

            @Override
            public void onErase(String id) {
                try {
                    send(new JSONObject().put("type", "erase").put("id", id));
                } catch (JSONException ignored) {
                }
            }
        });

        Button btnPen = findViewById(R.id.btnPen);
        Button btnEraser = findViewById(R.id.btnEraser);
        btnPen.setEnabled(false);                        // 預設是筆;目前選中的按鈕反灰
        btnPen.setOnClickListener(v -> {
            drawView.setEraser(false);
            btnPen.setEnabled(false);
            btnEraser.setEnabled(true);
        });
        btnEraser.setOnClickListener(v -> {
            drawView.setEraser(true);
            btnPen.setEnabled(true);
            btnEraser.setEnabled(false);
        });
        findViewById(R.id.btnUndo).setOnClickListener(v -> sendType("undo"));
        findViewById(R.id.btnClearMine).setOnClickListener(v -> sendType("clear_mine"));

        tvTitle.setText(name + " @ " + ip + ":" + port);

        btnLeave.setOnClickListener(v -> {
            leaving = true;
            closeSocket();
            finish();
        });

        connect(name, ip, port);
    }

    private void connect(String name, String ip, int port) {
        new Thread(() -> {
            try {
                Socket s = new Socket();
                s.connect(new InetSocketAddress(ip, port), CONNECT_TIMEOUT_MS);
                socket = s;
                if (leaving) {                       // 連線完成前就按了 Leave
                    s.close();
                    return;
                }
                out = new PrintWriter(s.getOutputStream(), true);
                JSONObject join = new JSONObject();
                join.put("type", "join");
                join.put("name", name);
                out.println(join.toString());        // 第一行:join
                log("Connected");

                BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
                String line;
                while ((line = in.readLine()) != null) {
                    handleMessage(new JSONObject(line));
                }
                if (!leaving) exitWithToast("Server closed the connection");
            } catch (IOException | JSONException e) {
                if (!leaving) exitWithToast("Connection failed: " + e.getMessage());
            }
        }).start();
    }

    // 處理 Server 傳來的訊息(在背景執行緒讀到,改畫面要切回主執行緒)
    private void handleMessage(JSONObject m) throws JSONException {
        String type = m.optString("type");
        if ("welcome".equals(type)) {
            String uid = m.getString("userId");
            int color = m.getInt("color");
            org.json.JSONArray snap = m.getJSONArray("strokes");
            runOnUiThread(() -> {
                try {
                    drawView.loadSnapshot(snap);
                } catch (JSONException ignored) {
                }
                drawView.setMe(uid, color);
                log("Welcome! your id=" + uid);
            });
        } else if ("remove_stroke".equals(type)) {
            String id = m.getString("id");
            runOnUiThread(() -> drawView.removeStroke(id));
        } else if ("notice".equals(type)) {
            String text = m.getString("text");
            runOnUiThread(() -> showNotice(text));
        } else if ("clear_all".equals(type)) {
            runOnUiThread(() -> drawView.clear());
        } else if ("kicked".equals(type)) {
            leaving = true;                      // 之後連線中斷不要再報「Server closed」
            exitWithToast("You were kicked by the server");
        } else if ("remove_user_strokes".equals(type)) {
            String owner = m.getString("owner");
            runOnUiThread(() -> drawView.removeOwner(owner));
        } else if ("draw".equals(type)) {
            String id = m.getString("id");
            String owner = m.getString("owner");
            int color = m.getInt("color");
            String phase = m.getString("phase");
            float x = (float) m.getDouble("x");
            float y = (float) m.getDouble("y");
            runOnUiThread(() -> drawView.applyRemote(id, owner, color, phase, x, y));
        }
    }

    private void sendType(String type) {
        try {
            send(new JSONObject().put("type", type));
        } catch (JSONException ignored) {
        }
    }

    // 通知欄:顯示最新訊息,4 秒後自動隱藏
    private void showNotice(String text) {
        tvNotice.setText(text);
        tvNotice.setVisibility(android.view.View.VISIBLE);
        tvNotice.removeCallbacks(hideNotice);
        tvNotice.postDelayed(hideNotice, 4000);
    }

    private final Runnable hideNotice = () -> tvNotice.setVisibility(android.view.View.INVISIBLE);

    private void send(JSONObject m) {
        PrintWriter w = out;
        if (w == null) return;
        sender.execute(() -> w.println(m.toString()));
    }

    private void closeSocket() {
        new Thread(() -> {
            try {
                if (socket != null) socket.close();
            } catch (IOException ignored) {
            }
        }).start();
    }

    private void exitWithToast(String text) {
        runOnUiThread(() -> {
            Toast.makeText(getApplicationContext(), text, Toast.LENGTH_LONG).show();
            finish();
        });
    }

    private void log(String text) {
        runOnUiThread(() -> {
            tvLog.append(text + "\n");
            scrollView.post(() -> scrollView.fullScroll(ScrollView.FOCUS_DOWN));
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        leaving = true;
        sender.shutdown();
        closeSocket();
    }
}
