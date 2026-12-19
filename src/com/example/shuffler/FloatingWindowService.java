package com.example.shuffler;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

public class FloatingWindowService extends Service {

    public static volatile boolean isRunning = false;
    private static volatile FloatingWindowService instance;

    private WindowManager wm;
    private TextView floatingView;
    private WindowManager.LayoutParams params;

    private final Handler touchHandler = new Handler(Looper.getMainLooper());
    private Runnable longPressRunnable;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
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
        if (floatingView == null) {
            createFloating();
        }
        updateButtonText();
        isRunning = true;
        return START_STICKY;
    }

    public static void refreshButtonText() {
        FloatingWindowService s = instance;
        if (s != null && s.floatingView != null) {
            s.updateButtonText();
        }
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

        final TextView btn = new TextView(this);
        btn.setText("打乱");
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(14);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setPadding(dp(20), dp(12), dp(20), dp(12));
        btn.setGravity(Gravity.CENTER);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#E67bc87f"));
        bg.setCornerRadius(dp(24));
        btn.setBackground(bg);
        btn.setElevation(dp(4));

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 100;
        params.y = 300;

        btn.setOnTouchListener(new View.OnTouchListener() {
            float dx0, dy0;
            int ox, oy;
            long t0;
            boolean moved;
            boolean longPressed;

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

                        if (longPressRunnable != null) {
                            touchHandler.removeCallbacks(longPressRunnable);
                        }
                        longPressRunnable = new Runnable() {
                            @Override public void run() {
                                if (!moved) {
                                    longPressed = true;
                                    toggleMode();
                                }
                            }
                        };
                        touchHandler.postDelayed(longPressRunnable, 600);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - dx0;
                        float dy = e.getRawY() - dy0;
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                            moved = true;
                            if (longPressRunnable != null) {
                                touchHandler.removeCallbacks(longPressRunnable);
                            }
                        }
                        if (moved) {
                            params.x = ox + (int) dx;
                            params.y = oy + (int) dy;
                            wm.updateViewLayout(v, params);
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (longPressRunnable != null) {
                            touchHandler.removeCallbacks(longPressRunnable);
                        }
                        if (!moved && !longPressed
                                && System.currentTimeMillis() - t0 < 400) {
                            doShuffle();
                        }
                        return true;
                }
                return false;
            }
        });

        floatingView = btn;
        wm.addView(floatingView, params);
    }

    private void toggleMode() {
        if (MainActivity.currentMode == MainActivity.MODE_SHUFFLE) {
            MainActivity.currentMode = MainActivity.MODE_MOXI;
            toast("已切换为：雾溪文字\n再次点击悬浮窗即可转换");
        } else {
            MainActivity.currentMode = MainActivity.MODE_SHUFFLE;
            toast("已切换为：打乱模式\n再次点击悬浮窗即可打乱");
        }
        updateButtonText();
        if (MainActivity.modeChangeListener != null) {
            MainActivity.modeChangeListener.run();
        }
    }

    private void updateButtonText() {
        if (floatingView != null) {
            floatingView.setText(
                    MainActivity.currentMode == MainActivity.MODE_MOXI ? "雾溪" : "打乱");
        }
    }

    private void doShuffle() {
        ShufflerAccessibilityService svc = ShufflerAccessibilityService.getInstance();
        if (svc == null) {
            toast("无障碍服务未开启");
            return;
        }
        String err = svc.shuffleCurrentEditText();
        if (err != null) {
            toast("转换失败：" + err);
        }
        // 成功时静默
    }

    private void toast(String s) {
        FloatingToast.show(this, s);
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        instance = null;
        if (longPressRunnable != null) {
            touchHandler.removeCallbacks(longPressRunnable);
        }
        if (floatingView != null && wm != null) {
            try {
                wm.removeView(floatingView);
            } catch (Exception ignored) {
            }
            floatingView = null;
        }
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}