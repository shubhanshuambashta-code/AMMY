package app.ammy.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private TextView status;
    private Button listen;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            status.setText(ListenerService.status + "\nPhone controls " +
                (PhoneControls.active == null ? "off" : "on"));
            listen.setText(ListenerService.running ? "Stop listening" : "Start listening");
            handler.postDelayed(this, 400);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        int background = Color.rgb(17, 30, 26);
        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(background);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(24), dp(36), dp(24), dp(28));
        scroll.addView(layout);
        setContentView(scroll);

        TextView title = label("AMMY", 48);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        layout.addView(title);
        layout.addView(label("Say “Hey AMMY” followed by a command.", 20));
        status = label("", 16);
        layout.addView(status);

        listen = new Button(this);
        listen.setMinHeight(dp(52));
        listen.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffbbf7d6));
        listen.setTextColor(0xff112922);
        listen.setOnClickListener(view -> {
            if (ListenerService.running) {
                stopService(new Intent(this, ListenerService.class));
            } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, 1);
            } else {
                startListening();
            }
        });
        layout.addView(listen);
        Button controls = new Button(this);
        controls.setMinHeight(dp(52));
        controls.setText("Accessibility settings");
        controls.setOnClickListener(view -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        layout.addView(controls);
        layout.addView(label("Enable AMMY phone controls in Accessibility settings for app and screen commands.", 16));
        layout.addView(label("Try saying", 20));
        layout.addView(label("Hey AMMY, Google search for train times\nHey AMMY, open WhatsApp\nHey AMMY, type I’ll be there at six\nHey AMMY, send reply\nHey AMMY, read screen\nHey AMMY, stop listening", 16));
    }

    private void startListening() {
        startForegroundService(new Intent(this, ListenerService.class));
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == 1 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startListening();
        } else if (code == 1) {
            ListenerService.status = "Microphone permission is needed to listen.";
        }
    }

    @Override protected void onResume() { super.onResume(); handler.post(refresh); }
    @Override protected void onPause() { handler.removeCallbacks(refresh); super.onPause(); }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private TextView label(String text, int size) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(0xffeefaf4);
        view.setLineSpacing(dp(4), 1f);
        view.setPadding(0, dp(5), 0, dp(17));
        return view;
    }
}
