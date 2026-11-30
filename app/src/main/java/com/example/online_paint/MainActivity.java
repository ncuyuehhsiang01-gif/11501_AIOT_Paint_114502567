package com.example.online_paint;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/** Server 第一頁:輸入 Server 名稱,交給第二頁(ServerActivity)。 */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        EditText etServerName = findViewById(R.id.etServerName);
        Button btnStart = findViewById(R.id.btnStart);

        btnStart.setOnClickListener(v -> {
            String name = etServerName.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(this, "Please enter a server name", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent intent = new Intent(this, ServerActivity.class);
            intent.putExtra(ServerActivity.EXTRA_NAME, name);
            startActivity(intent);
        });
    }
}
