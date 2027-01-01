package test.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/** Writes down what happens to it. tools/emulator.py builds it several times, as apps that each behave differently. */
public class Main extends Activity {
    private static int created;
    private void say(String s) { Log.i("TESTAPP", getPackageName().substring(5) + " " + s); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state); say("created " + ++created);
        LinearLayout column = new LinearLayout(this); column.setOrientation(LinearLayout.VERTICAL); column.setBackgroundColor(0xff224466);
        TextView title = new TextView(this); title.setText(getPackageName()); title.setTextSize(30); column.addView(title);
        for (int i = 0; i < 3; i++) {
            final int n = i; Button b = new Button(this); b.setText("button " + n); b.setOnClickListener(v -> say("clicked " + n)); b.setOnFocusChangeListener((v, has) -> { if (has) say("focus " + n); }); column.addView(b);
        }
        setContentView(column); if (getPackageName().endsWith("snoop")) snoop();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) { if (e.getAction() == KeyEvent.ACTION_DOWN) say("key " + KeyEvent.keyCodeToString(e.getKeyCode()) + " from " + e.getDevice().getName()); return super.dispatchKeyEvent(e); }
    @Override public boolean dispatchTouchEvent(MotionEvent e) { if (e.getActionMasked() == MotionEvent.ACTION_DOWN) say("touch " + (int) e.getRawX() + "," + (int) e.getRawY()); return super.dispatchTouchEvent(e); }

    // ---------- an app that tries to find out about the others ----------
    private static final String TARGET = "io.github.ronyeh2.couchpad";
    private void snoop() {
        for (String f : new String[] { "log/log.txt", "profiles/test.plain.conf", "adbkey" }) try (FileInputStream in = new FileInputStream("/data/data/" + TARGET + "/files/" + f)) { in.read(); say("LEAK read " + f); } catch (IOException e) { say("kept out of " + f); }
        for (String c : new String[] { "ui.OpenEditor", "ui.GameActivity", "ui.SettingsActivity", "ui.OptionsActivity" }) try { startActivity(to(c)); say("LEAK opened " + c); } catch (SecurityException e) { say("kept out of " + c); }
        try { startForegroundService(to("session.SessionService")); say("LEAK started a session"); } catch (SecurityException e) { say("kept out of a session"); }
        say("sees other processes: " + (new File("/proc").list((d, n) -> n.matches("\\d+") && new File("/proc/" + n + "/cmdline").canRead()).length - 1));
    }
    private Intent to(String c) { return new Intent().setClassName(TARGET, TARGET + "." + c).putExtra("edit", "test.plain").putExtra("app", "test.plain").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); }
}
