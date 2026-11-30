package com.example.client;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/** Client 第一頁:輸入名稱 / IP / Port,檢查後交給第二頁(PaintActivity)去連線。 */
public class MainActivity extends AppCompatActivity {

    private EditText etName, etIp, etPort;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etName = findViewById(R.id.etName);
        etIp = findViewById(R.id.etIp);
        etPort = findViewById(R.id.etPort);
        Button btnConnect = findViewById(R.id.btnConnect);

        btnConnect.setOnClickListener(v -> goToPaint());
    }

    private void goToPaint() {
        String name = etName.getText().toString().trim();
        String ip = etIp.getText().toString().trim();
        String portText = etPort.getText().toString().trim();

        if (name.isEmpty() || ip.isEmpty() || portText.isEmpty()) {
            Toast.makeText(this, "Please enter name, IP and port", Toast.LENGTH_SHORT).show();
            return;
        }

        int port;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException e) {
            Toast.makeText(this, "Invalid port", Toast.LENGTH_SHORT).show();
            return;
        }

        Intent intent = new Intent(this, PaintActivity.class);
        intent.putExtra(PaintActivity.EXTRA_NAME, name);
        intent.putExtra(PaintActivity.EXTRA_IP, ip);
        intent.putExtra(PaintActivity.EXTRA_PORT, port);
        startActivity(intent);
    }
}
