package ol.noomi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.io.OutputStream;

public class OverlayService extends Service {
    // Command mailbox read by the Zygisk module (noomi_mod.h, poll_cmd).
    private static final String CMD_FILE = "/data/user/0/com.JamesWest.NoomiClone/files/cmd";

    private WindowManager wm;
    private LinearLayout root;
    private WindowManager.LayoutParams lp;
    private HandlerThread workerThread;
    private Handler worker;
    private Process su;
    private OutputStream suIn;
    private float dragDx, dragDy;
    private int dragX, dragY;

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationChannel ch = new NotificationChannel("noomi", "noomi overlay",
                NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        Notification n = new Notification.Builder(this, "noomi")
                .setContentTitle("noomi overlay running")
                .setSmallIcon(android.R.drawable.ic_media_pause)
                .build();
        startForeground(1, n);

        workerThread = new HandlerThread("noomi-su");
        workerThread.start();
        worker = new Handler(workerThread.getLooper());

        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        buildUi();
    }

    private void send(final String cmd) {
        worker.post(() -> {
            try {
                if (suIn == null) {
                    su = Runtime.getRuntime().exec(new String[]{"su", "-mm"});
                    suIn = su.getOutputStream();
                }
                suIn.write(("echo '" + cmd + "' > " + CMD_FILE + " 2>/dev/null\n").getBytes());
                suIn.flush();
            } catch (IOException e) {
                suIn = null;
            }
        });
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(24, 16, 24, 16);
        return b;
    }

    private Button tap(String label, final String cmd) {
        Button b = button(label);
        b.setOnClickListener(v -> send(cmd));
        return b;
    }

    private Button hold(String label, final String downCmd, final String upCmd) {
        Button b = button(label);
        b.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                send(downCmd);
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                send(upCmd);
            }
            return true;
        });
        return b;
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.argb(150, 0, 0, 0));
        root.setPadding(8, 8, 8, 8);

        LinearLayout row1 = new LinearLayout(this);
        LinearLayout row2 = new LinearLayout(this);

        TextView handle = new TextView(this);
        handle.setText("move");
        handle.setTextColor(Color.WHITE);
        handle.setPadding(16, 16, 16, 16);
        handle.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                dragDx = e.getRawX();
                dragDy = e.getRawY();
                dragX = lp.x;
                dragY = lp.y;
            } else if (a == MotionEvent.ACTION_MOVE) {
                lp.x = dragX + (int) (e.getRawX() - dragDx);
                lp.y = dragY + (int) (e.getRawY() - dragDy);
                wm.updateViewLayout(root, lp);
            }
            return true;
        });

        row1.addView(handle);
        row1.addView(tap("pause", "pause"));
        row1.addView(tap("play", "resume"));
        row1.addView(tap("step", "step 1"));
        row1.addView(hold("<< hold", "rewind 2", "pause"));
        row1.addView(tap("-1s", "back 50"));
        row1.addView(tap("-5s", "back 250"));

        row2.addView(tap("rec", "rec"));
        row2.addView(tap("stop", "stop"));
        row2.addView(tap("replay", "play"));
        Button close = button("close");
        close.setOnClickListener(v -> stopSelf());
        row2.addView(close);

        root.addView(row1);
        root.addView(row2);

        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 20;
        lp.y = 200;
        wm.addView(root, lp);
    }

    @Override
    public void onDestroy() {
        if (root != null) {
            wm.removeView(root);
            root = null;
        }
        if (su != null) su.destroy();
        if (workerThread != null) workerThread.quitSafely();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
