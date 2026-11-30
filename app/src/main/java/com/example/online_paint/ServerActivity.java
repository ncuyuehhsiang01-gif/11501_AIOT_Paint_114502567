package com.example.online_paint;

import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Server 第二頁(階段 0 骨架)。
 * 目前只負責:啟動 ServerSocket、接受多個 Client、記錄進出、Leave 時安全關閉。
 * 之後階段會在這裡加上畫布、使用者列表、踢出/清除。
 */
public class ServerActivity extends AppCompatActivity {

    public static final String EXTRA_NAME = "name";
    private static final int PORT = 8080;

    private TextView tvTitle, tvLog;
    private ScrollView scrollView;

    private String serverName;
    private volatile String localIp;
    private volatile ServerSocket serverSocket;

    // 多執行緒同時增減,所以用 CopyOnWriteArrayList
    private final List<ClientInfo> clients = new CopyOnWriteArrayList<>();
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);

    /** 一位連線中的使用者(之後會再加 color、strokes 等欄位) */
    private static class ClientInfo {
        final Socket socket;
        final PrintWriter out;
        final String name;
        final String ip;

        ClientInfo(Socket socket, PrintWriter out, String name, String ip) {
            this.socket = socket;
            this.out = out;
            this.name = name;
            this.ip = ip;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_server);

        tvTitle = findViewById(R.id.tvTitle);
        tvLog = findViewById(R.id.tvLog);
        scrollView = findViewById(R.id.scrollView);
        Button btnLeave = findViewById(R.id.btnLeave);

        serverName = getIntent().getStringExtra(EXTRA_NAME);
        updateTitle();

        btnLeave.setOnClickListener(v -> {
            shutdown();
            finish();
        });

        startServer();
    }

    private void startServer() {
        new Thread(() -> {
            try {
                ServerSocket ss = new ServerSocket(PORT);
                serverSocket = ss;
                localIp = getLocalIpAddress();
                updateTitle();
                log("Server started (" + (localIp == null ? "unknown IP" : localIp) + ":" + PORT + ")");

                while (true) {
                    Socket client = ss.accept();
                    new Thread(() -> handleClient(client)).start();
                }
            } catch (IOException e) {
                if (shuttingDown.get()) return;
                if (serverSocket == null) {          // 還沒綁定成功 = 啟動失敗
                    runOnUiThread(() -> {
                        Toast.makeText(getApplicationContext(),
                                "Cannot start server: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        finish();
                    });
                } else {
                    log("Server stopped");
                }
            }
        }).start();
    }

    private void handleClient(Socket client) {
        ClientInfo info = null;
        try {
            BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream()));
            PrintWriter out = new PrintWriter(client.getOutputStream(), true);

            String name = in.readLine();             // 第一行 = 使用者名稱(階段 2 會改成 JSON join)
            if (name == null) return;

            String ip = client.getInetAddress().getHostAddress();
            info = new ClientInfo(client, out, name, ip);
            clients.add(info);
            updateTitle();
            log("Joined: " + name + " (" + ip + ")");

            while (in.readLine() != null) {
                // 階段 0:先不處理內容,只維持連線;階段 2 開始處理畫圖訊息
            }
        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            if (info != null) {
                clients.remove(info);
                updateTitle();
                if (!shuttingDown.get()) log("Left: " + info.name);
            }
            closeQuietly(client);
        }
    }

    // 關閉所有 Client 連線,再關 ServerSocket(用旗標避免重複關閉)
    private void shutdown() {
        if (!shuttingDown.compareAndSet(false, true)) return;
        new Thread(() -> {
            for (ClientInfo c : clients) closeQuietly(c.socket);
            clients.clear();
            try {
                if (serverSocket != null) serverSocket.close();
            } catch (IOException ignored) {
            }
        }).start();
    }

    private void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    private void updateTitle() {
        runOnUiThread(() -> tvTitle.setText(serverName + " | "
                + (localIp == null ? "..." : localIp) + ":" + PORT
                + " | online: " + clients.size()));
    }

    private void log(String text) {
        runOnUiThread(() -> {
            tvLog.append(text + "\n");
            scrollView.post(() -> scrollView.fullScroll(ScrollView.FOCUS_DOWN));
        });
    }

    private static String getLocalIpAddress() {
        try {
            for (Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
                 en.hasMoreElements(); ) {
                NetworkInterface intf = en.nextElement();
                for (Enumeration<InetAddress> addrs = intf.getInetAddresses(); addrs.hasMoreElements(); ) {
                    InetAddress addr = addrs.nextElement();
                    if (!addr.isLoopbackAddress() && addr instanceof Inet4Address) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (SocketException ex) {
            Log.e("ServerActivity", "getLocalIpAddress failed", ex);
        }
        return null;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        shutdown();
    }
}
