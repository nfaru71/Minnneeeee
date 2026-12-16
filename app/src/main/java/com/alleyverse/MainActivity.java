package com.alleyverse;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.net.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private ExecutorService network = Executors.newCachedThreadPool();
    private ServerSocket server;
    private Socket socket;
    private TextView status;
    private EditText ipInput;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            );
            buildScreen();
        } catch (Throwable error) {
            showFatalError(error);
        }
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(24, 32, 24, 32);
        root.setBackgroundColor(Color.rgb(20, 32, 43));

        TextView title = new TextView(this);
        title.setText("ALLEYVERSE");
        title.setTextColor(Color.WHITE);
        title.setTextSize(30);
        title.setGravity(Gravity.CENTER);
        title.setTypeface(null, 1);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = new TextView(this);
        subtitle.setText("نسخه آزمایشی اتصال محلی");
        subtitle.setTextColor(Color.LTGRAY);
        subtitle.setTextSize(16);
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(-1, -2);
        subParams.topMargin = 12;
        root.addView(subtitle, subParams);

        status = new TextView(this);
        status.setText("برای شروع، میزبان یا اتصال را انتخاب کن.");
        status.setTextColor(Color.WHITE);
        status.setTextSize(16);
        status.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = 28;
        root.addView(status, statusParams);

        Button host = new Button(this);
        host.setText("میزبان شو");
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-1, -2);
        buttonParams.topMargin = 20;
        root.addView(host, buttonParams);
        host.setOnClickListener(v -> startHost());

        ipInput = new EditText(this);
        ipInput.setSingleLine(true);
        ipInput.setHint("IP گوشی میزبان، مثلاً 192.168.1.5");
        ipInput.setTextColor(Color.WHITE);
        ipInput.setHintTextColor(Color.LTGRAY);
        ipInput.setInputType( android.text.InputType.TYPE_CLASS_TEXT);
        LinearLayout.LayoutParams ipParams = new LinearLayout.LayoutParams(-1, -2);
        ipParams.topMargin = 14;
        root.addView(ipInput, ipParams);

        Button join = new Button(this);
        join.setText("اتصال به میزبان");
        root.addView(join, new LinearLayout.LayoutParams(-1, -2));
        join.setOnClickListener(v -> joinHost());

        TextView note = new TextView(this);
        note.setText("هر دو گوشی باید به یک Wi-Fi یا هات‌اسپات متصل باشند. پورت اتصال: 8888");
        note.setTextColor(Color.LTGRAY);
        note.setTextSize(13);
        note.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(-1, -2);
        noteParams.topMargin = 24;
        root.addView(note, noteParams);

        setContentView(root);
    }

    private void startHost() {
        status.setText("در حال فعال‌کردن میزبان...");
        network.execute(() -> {
            try {
                server = new ServerSocket(8888);
                runOnUiThread(() -> status.setText("میزبان فعال شد. گوشی دیگر را به همین شبکه وصل کن و IP این گوشی را وارد کن."));
                while (!isFinishing()) {
                    Socket incoming = server.accept();
                    socket = incoming;
                    String remote = incoming.getInetAddress().getHostAddress();
                    runOnUiThread(() -> status.setText("یک گوشی متصل شد: " + remote));
                }
            } catch (Exception e) {
                runOnUiThread(() -> status.setText("خطای میزبان: " + e.getMessage()));
            }
        });
    }

    private void joinHost() {
        String address = ipInput.getText().toString().trim();
        if (address.isEmpty()) {
            status.setText("اول IP گوشی میزبان را وارد کن.");
            return;
        }
        status.setText("در حال اتصال...");
        network.execute(() -> {
            try {
                Socket outgoing = new Socket();
                outgoing.connect(new InetSocketAddress(address, 8888), 5000);
                socket = outgoing;
                runOnUiThread(() -> status.setText("اتصال محلی برقرار شد."));
            } catch (Exception e) {
                runOnUiThread(() -> status.setText("اتصال ناموفق: " + e.getMessage()));
            }
        });
    }

    private void showFatalError(Throwable error) {
        TextView message = new TextView(this);
        message.setTextColor(Color.WHITE);
        message.setTextSize(16);
        message.setPadding(24, 24, 24, 24);
        message.setBackgroundColor(Color.rgb(80, 20, 20));
        message.setText("خطای اجرای برنامه:\\n" + error.getClass().getSimpleName() + ": " + error.getMessage());
        setContentView(message);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        try { if (server != null) server.close(); } catch (Exception ignored) {}
        network.shutdownNow();
    }
}
