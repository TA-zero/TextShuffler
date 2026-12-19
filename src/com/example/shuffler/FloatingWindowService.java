package com.example.shuffler;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

public class FloatingWindowService extends Service {

    public static final int FLOAT_MODE_CLASSIC = 0;
    public static final int FLOAT_MODE_COMPAT = 1;
    public static volatile int floatMode = FLOAT_MODE_CLASSIC;

    public static volatile boolean isRunning = false;
    private static volatile FloatingWindowService instance;

    private static final String PREFS_NAME = "shuffler_prefs";
    private static final String KEY_FLOAT_MODE = "float_mode";

    private WindowManager wm;
    private FrameLayout rootContainer;
    private TextView capsuleView;
    private WindowManager.LayoutParams params;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable longPressRunnable;

    private int capsuleWidth, capsuleHeight;

    public static int getSavedFloatMode(Context ctx) {
        SharedPreferences sp = ctx.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        return sp.getInt(KEY_FLOAT_MODE, FLOAT_MODE_CLASSIC);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        int saved = sp.getInt(KEY_FLOAT_MODE, FLOAT_MODE_CLASSIC);
        floatMode = (saved == FLOAT_MODE_COMPAT) ? FLOAT_MODE_COMPAT : FLOAT_MODE_CLASSIC;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            startForeground(1, makeNotification());
        } catch (Exception ignored) {
        }
        if (rootContainer == null) {
            createFloating();
        }
        isRunning = true;
        return START_STICKY;
    }

    public static void setFloatMode(Context ctx, int mode) {
        floatMode = mode;
        if (ctx != null) {
            SharedPreferences sp = ctx.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            sp.edit().putInt(KEY_FLOAT_MODE, mode).apply();
        }
        refreshMode();
    }

    public static void refreshButtonText() {
        FloatingWindowService s = instance;
        if (s != null) s.updateCapsuleText();
    }

    public static void refreshMode() {
        FloatingWindowService s = instance;
        if (s != null) s.updateCapsuleText();
    }

    private Notification makeNotification() {
        String channelId = "shuffler_float";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && nm.getNotificationChannel(channelId) == null) {
                NotificationChannel ch = new NotificationChannel(
                        channelId, "打乱器悬浮窗", NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
            return new Notification.Builder(this, channelId)
                    .setContentTitle("文字打乱器")
                    .setContentText("悬浮窗运行中")
                    .setSmallIcon(android.R.drawable.ic_menu_edit)
                    .build();
        }
        return new Notification.Builder(this)
                .setContentTitle("文字打乱器")
                .setContentText("悬浮窗运行中")
                .setSmallIcon(android.R.drawable.ic_menu_edit)
                .build();
    }

    private void createFloating() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        capsuleWidth = dp(76);
        capsuleHeight = dp(44);

        rootContainer = new FrameLayout(this);

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        params = new WindowManager.LayoutParams(
                capsuleWidth,
                capsuleHeight,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 100;
        params.y = 200;

        capsuleView = new TextView(this);
        capsuleView.setText(MainActivity.currentMode == MainActivity.MODE_MOXI ? "雾溪" : "打乱");
        capsuleView.setTextColor(Color.WHITE);
        capsuleView.setTextSize(13);
        capsuleView.setTypeface(null, Typeface.BOLD);
        capsuleView.setGravity(Gravity.CENTER);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#E67bc87f"));
        bg.setCornerRadius(dp(22));
        capsuleView.setBackground(bg);

        capsuleView.setOnTouchListener(new View.OnTouchListener() {
            float dx0, dy0;
            int ox, oy;
            long t0;
            boolean moved, longPressed;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        dx0 = e.getRawX();
                        dy0 = e.getRawY();
                        ox = params.x;
                        oy = params.y;
                        t0 = System.currentTimeMillis();
                        moved = false;
                        longPressed = false;
                        if (longPressRunnable != null) handler.removeCallbacks(longPressRunnable);
                        longPressRunnable = new Runnable() {
                            @Override public void run() {
                                if (!moved) {
                                    longPressed = true;
                                    toggleMode();
                                }
                            }
                        };
                        handler.postDelayed(longPressRunnable, 600);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - dx0;
                        float dy = e.getRawY() - dy0;
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                            moved = true;
                            if (longPressRunnable != null) handler.removeCallbacks(longPressRunnable);
                        }
                        if (moved) {
                            params.x = ox + (int) dx;
                            params.y = oy + (int) dy;
                            pushParams();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (longPressRunnable != null) handler.removeCallbacks(longPressRunnable);
                        if (moved) {
                            clampPosition();
                            pushParams();
                        } else if (!longPressed && System.currentTimeMillis() - t0 < 400) {
                            onCapsuleClick();
                        }
                        return true;
                }
                return false;
            }
        });

        rootContainer.addView(capsuleView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        wm.addView(rootContainer, params);
    }

    private void onCapsuleClick() {
        if (floatMode == FLOAT_MODE_COMPAT) {
            openInputPanel();
        } else {
            doShuffle();
        }
    }

    private void openInputPanel() {
        try {
            Intent intent = new Intent(this, InputPanelActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(this, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT
                            | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                            ? PendingIntent.FLAG_IMMUTABLE : 0));
            pi.send();
        } catch (Exception e) {
            try {
                Intent intent = new Intent(this, InputPanelActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (Exception ignored) {}
        }
    }

    private void toggleMode() {
        if (MainActivity.currentMode == MainActivity.MODE_SHUFFLE) {
            MainActivity.currentMode = MainActivity.MODE_MOXI;
            toast("已切换为：雾溪文字");
        } else {
            MainActivity.currentMode = MainActivity.MODE_SHUFFLE;
            toast("已切换为：打乱模式");
        }
        updateCapsuleText();
        if (MainActivity.modeChangeListener != null) {
            MainActivity.modeChangeListener.run();
        }
    }

    private void updateCapsuleText() {
        if (capsuleView != null) {
            capsuleView.setText(MainActivity.currentMode == MainActivity.MODE_MOXI ? "雾溪" : "打乱");
        }
    }

    private void doShuffle() {
        ShufflerAccessibilityService svc = ShufflerAccessibilityService.getInstance();
        if (svc == null) {
            toast("无障碍服务未开启");
            return;
        }
        String err = svc.shuffleCurrentEditText();
        if (err != null) toast("转换失败：" + err);
    }

    private void pushParams() {
        if (wm != null && rootContainer != null && rootContainer.isAttachedToWindow()) {
            try {
                wm.updateViewLayout(rootContainer, params);
            } catch (Exception ignored) {
            }
        }
    }

    private void clampPosition() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int maxX = Math.max(0, dm.widthPixels - capsuleWidth);
        int maxY = Math.max(0, dm.heightPixels - capsuleHeight);
        params.x = Math.min(Math.max(0, params.x), maxX);
        params.y = Math.min(Math.max(0, params.y), maxY);
    }

    private void toast(String s) {
        FloatingToast.show(this, s);
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        instance = null;
        if (longPressRunnable != null) handler.removeCallbacks(longPressRunnable);
        if (rootContainer != null && wm != null) {
            try {
                wm.removeView(rootContainer);
            } catch (Exception ignored) {
            }
            rootContainer = null;
        }
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}