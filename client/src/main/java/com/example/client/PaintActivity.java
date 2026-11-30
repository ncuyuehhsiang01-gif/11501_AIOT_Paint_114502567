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

        DrawView drawView = findViewById(R.id.drawView);
        drawView.setMe(name, android.graphics.Color.RED);   // 階段 3 起顏色改由 Server 指定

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
                out.println(name);                   // 第一行:送出名稱(階段 2 會改成 JSON join)
                log("Connected");

                BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
                String line;
                while ((line = in.readLine()) != null) {
                    log(line);
                }
                if (!leaving) exitWithToast("Server closed the connection");
            } catch (IOException e) {
                if (!leaving) exitWithToast("Connection failed: " + e.getMessage());
            }
        }).start();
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
        closeSocket();
    }
}
