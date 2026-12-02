package com.example.online_paint;

import android.os.Bundle;
import android.util.Log;
import android.graphics.Color;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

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
    private DrawView drawView;
    private LinearLayout userList;

    private String serverName;
    private volatile String localIp;
    private volatile ServerSocket serverSocket;

    // 多執行緒同時增減,所以用 CopyOnWriteArrayList
    private final List<ClientInfo> clients = new CopyOnWriteArrayList<>();
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);

    // Server 是「唯一的真相」:所有線條都存這裡,新加入的人從這裡拿快照
    private final Object lock = new Object();                         // 保護 strokes 與 clients 的一致性
    private final Map<String, Stroke> strokes = new LinkedHashMap<>();
    private final AtomicInteger nextUserId = new AtomicInteger(1);
    private int nextColorIndex = 0;
    private static final int[] PALETTE = {
            0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFFFB8C00,
            0xFF8E24AA, 0xFF00ACC1, 0xFF6D4C41, 0xFFD81B60};

    /** 一位連線中的使用者 */
    private static class ClientInfo {
        final Socket socket;
        final PrintWriter out;
        final String name;
        final String ip;
        final String id;      // Server 指派的使用者編號,也是線條的 owner
        final int color;

        ClientInfo(Socket socket, PrintWriter out, String name, String ip, String id, int color) {
            this.socket = socket;
            this.out = out;
            this.name = name;
            this.ip = ip;
            this.id = id;
            this.color = color;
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
        Button btnClearAll = findViewById(R.id.btnClearAll);
        drawView = findViewById(R.id.drawView);       // Server 的畫布只顯示,不能畫(沒有 setMe)
        userList = findViewById(R.id.userList);
        btnClearAll.setOnClickListener(v -> clearAll());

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

            // 第一行必須是 {"type":"join","name":"..."}
            String first = in.readLine();
            if (first == null) return;
            JSONObject join = new JSONObject(first);
            if (!"join".equals(join.optString("type"))) return;
            String name = join.optString("name", "?");

            String ip = client.getInetAddress().getHostAddress();
            String id = String.valueOf(nextUserId.getAndIncrement());

            synchronized (lock) {
                int color = pickColor();
                info = new ClientInfo(client, out, name, ip, id, color);

                // welcome = 你的編號 + 你的顏色 + 目前畫布上所有線條(快照)
                JSONObject welcome = new JSONObject();
                welcome.put("type", "welcome");
                welcome.put("userId", id);
                welcome.put("color", color);
                JSONArray arr = new JSONArray();
                for (Stroke st : strokes.values()) arr.put(strokeToJson(st));
                welcome.put("strokes", arr);
                out.println(welcome.toString());

                clients.add(info);
                for (ClientInfo c : clients) if (c != info) sendNotice(c, name + " joined");
            }
            updateTitle();
            log("Joined: " + name + " (" + ip + ")");

            String line;
            while ((line = in.readLine()) != null) {
                handleMessage(info, new JSONObject(line));
            }
        } catch (IOException | JSONException e) {
            e.printStackTrace();
        } finally {
            if (info != null) {
                removeClient(info);
                updateTitle();
                if (!shuttingDown.get()) log("Left: " + info.name);
            }
            closeQuietly(client);
        }
    }

    // 處理 Client 傳來的訊息(階段 2:只有 draw)
    private void handleMessage(ClientInfo from, JSONObject msg) throws JSONException {
        String type = msg.optString("type");
        if ("undo".equals(type)) {                           // 撤銷:刪掉這個人最後畫的一筆
            synchronized (lock) {
                String last = null;
                for (Stroke st : strokes.values()) if (st.owner.equals(from.id)) last = st.id;
                if (last != null) removeStrokeAndBroadcast(last);
            }
            return;
        }
        if ("erase".equals(type)) {                          // 橡皮擦:刪掉指定的一整筆
            synchronized (lock) {
                String id = msg.optString("id");
                Stroke target = strokes.get(id);
                if (target != null && target.owner.equals(from.id)) {   // 只能擦自己的筆跡
                    removeStrokeAndBroadcast(id);
                }
            }
            return;
        }
        if ("clear_mine".equals(type)) {                     // 清除自己畫的全部
            synchronized (lock) {
                strokes.values().removeIf(st -> st.owner.equals(from.id));
                broadcastAll(new JSONObject().put("type", "remove_user_strokes")
                        .put("owner", from.id).toString());
            }
            runOnUiThread(() -> drawView.removeOwner(from.id));
            return;
        }
        if (!"draw".equals(type)) return;
        String sid = msg.getString("id");
        String phase = msg.getString("phase");
        float x = (float) msg.getDouble("x");
        float y = (float) msg.getDouble("y");

        synchronized (lock) {
            Stroke st;
            if ("down".equals(phase)) {
                st = new Stroke(sid, from.id, from.color);
                strokes.put(sid, st);
            } else {
                st = strokes.get(sid);
                if (st == null) return;
            }
            st.points.add(new float[]{x, y});

            // 轉發給「其他人」(畫的人自己已經在本機畫了),補上 owner 與 color
            msg.put("owner", from.id);
            msg.put("color", from.color);
            String text = msg.toString();
            for (ClientInfo c : clients) {
                if (c != from) c.out.println(text);
            }
            final float fx = x, fy = y;
            runOnUiThread(() -> drawView.applyRemote(sid, from.id, from.color, phase, fx, fy));
        }
    }

    // 刪一筆並通知所有人(包含發起者);呼叫時必須已持有 lock
    private void removeStrokeAndBroadcast(String id) throws JSONException {
        strokes.remove(id);
        broadcastAll(new JSONObject().put("type", "remove_stroke").put("id", id).toString());
        runOnUiThread(() -> drawView.removeStroke(id));
    }

    // 送通知欄訊息;target 為 null = 全部人,否則只給那一位(呼叫時需在背景執行緒)
    private void sendNotice(ClientInfo target, String text) {
        try {
            String m = new JSONObject().put("type", "notice").put("text", text).toString();
            if (target != null) target.out.println(m);
            else broadcastAll(m);
        } catch (JSONException ignored) {
        }
    }

    // 選一個目前沒人用的顏色(有人離開後顏色會釋出重用);8 色都被用才會重複
    private int pickColor() {
        for (int c : PALETTE) {
            boolean used = false;
            for (ClientInfo ci : clients) if (ci.color == c) used = true;
            if (!used) return c;
        }
        return PALETTE[nextColorIndex++ % PALETTE.length];
    }

    // 使用者離開:從名單移除、刪掉他畫的所有線,並通知其他人同步刪除
    private void removeClient(ClientInfo info) {
        synchronized (lock) {
            clients.remove(info);
            if (shuttingDown.get()) return;
            strokes.values().removeIf(st -> st.owner.equals(info.id));
            runOnUiThread(() -> drawView.removeOwner(info.id));
            try {
                String text = new JSONObject()
                        .put("type", "remove_user_strokes")
                        .put("owner", info.id).toString();
                for (ClientInfo c : clients) c.out.println(text);
                sendNotice(null, info.name + " left");
            } catch (JSONException ignored) {
            }
        }
    }

    private static JSONObject strokeToJson(Stroke st) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", st.id);
        o.put("owner", st.owner);
        o.put("color", st.color);
        JSONArray pts = new JSONArray();
        for (float[] p : st.points) pts.put(new JSONArray().put(p[0]).put(p[1]));
        o.put("points", pts);
        return o;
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
        refreshUserList();
        runOnUiThread(() -> tvTitle.setText(serverName + " | "
                + (localIp == null ? "..." : localIp) + ":" + PORT
                + " | online: " + clients.size()));
    }

    // ---- Server 的管理功能 ----

    // 重建使用者列表:色塊 + 名稱/IP + [Clear] [Kick]
    private void refreshUserList() {
        runOnUiThread(() -> {
            userList.removeAllViews();
            for (ClientInfo c : clients) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);

                View dot = new View(this);
                dot.setBackgroundColor(c.color);
                int size = (int) (16 * getResources().getDisplayMetrics().density);
                LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(size, size);
                dp.setMargins(0, 0, size / 2, 0);
                row.addView(dot, dp);

                TextView tv = new TextView(this);
                tv.setText(c.name + "  (" + c.ip + ")");
                tv.setTextSize(14);
                row.addView(tv, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                Button clear = new Button(this);
                clear.setText("Clear");
                clear.setOnClickListener(v -> clearUser(c));
                row.addView(clear);

                Button kick = new Button(this);
                kick.setText("Kick");
                kick.setOnClickListener(v -> kick(c));
                row.addView(kick);

                userList.addView(row);
            }
        });
    }

    // 清除某人畫的線(通知所有人,包含他自己)
    private void clearUser(ClientInfo target) {
        new Thread(() -> {
            synchronized (lock) {
                strokes.values().removeIf(st -> st.owner.equals(target.id));
                broadcastAll("{\"type\":\"remove_user_strokes\",\"owner\":\"" + target.id + "\"}");
            }
            sendNotice(target, "Server cleared your strokes");
            runOnUiThread(() -> drawView.removeOwner(target.id));
            log("Cleared strokes of " + target.name);
        }).start();
    }

    // 踢出:先送 kicked 再關連線;之後 handleClient 的 finally 會把他的線清掉
    private void kick(ClientInfo target) {
        new Thread(() -> {
            target.out.println("{\"type\":\"kicked\"}");
            closeQuietly(target.socket);
            log("Kicked: " + target.name);
        }).start();
    }

    private void clearAll() {
        new Thread(() -> {
            synchronized (lock) {
                strokes.clear();
                broadcastAll("{\"type\":\"clear_all\"}");
            }
            sendNotice(null, "Server cleared the canvas");
            runOnUiThread(() -> drawView.clear());
            log("Cleared all");
        }).start();
    }

    private void broadcastAll(String text) {
        for (ClientInfo c : clients) c.out.println(text);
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
