package com.example.shuffler;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

public class FloatingToast {

    private static WindowManager sWm;
    private static View sView;
    private static final Handler sHandler = new Handler(Looper.getMainLooper());
    private static Runnable sRemoveRunnable;

    public static void show(final Context context, final String message) {
        if (context == null || message == null) return;

        final Context appCtx = context.getApplicationContext();

        // 没有悬浮窗权限时回退到系统 Toast（前台应用仍可正常显示）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && !Settings.canDrawOverlays(appCtx)) {
            try {
                Toast.makeText(appCtx, message, Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {}
            return;
        }

        sHandler.post(new Runnable() {
            @Override public void run() {
                try {
                    dismissInternal();

                    WindowManager wm = (WindowManager) appCtx.getSystemService(Context.WINDOW_SERVICE);
                    if (wm == null) return;

                    TextView tv = new TextView(appCtx);
                    tv.setText(message);
                    tv.setTextColor(Color.WHITE);
                    tv.setTextSize(14);
                    tv.setPadding(dp(appCtx, 20), dp(appCtx, 10),
                            dp(appCtx, 20), dp(appCtx, 10));
                    tv.setGravity(Gravity.CENTER);
                    tv.setMaxWidth(dp(appCtx, 300));
                    tv.setMaxLines(4);
                    tv.setEllipsize(TextUtils.TruncateAt.END);

                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor(Color.parseColor("#E6333333"));
                    bg.setCornerRadius(dp(appCtx, 24));
                    tv.setBackground(bg);
                    tv.setElevation(dp(appCtx, 6));

                    int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_PHONE;

                    WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            type,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                            PixelFormat.TRANSLUCENT);
                    lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                    lp.y = dp(appCtx, 160);

                    wm.addView(tv, lp);
                    sWm = wm;
                    sView = tv;

                    final WindowManager finalWm = wm;
                    final View finalView = tv;
                    sRemoveRunnable = new Runnable() {
                        @Override public void run() {
                            try {
                                finalWm.removeView(finalView);
                            } catch (Exception ignored) {}
                            if (sView == finalView) {
                                sView = null;
                                sWm = null;
                            }
                        }
                    };
                    sHandler.postDelayed(sRemoveRunnable, 1800);
                } catch (Exception e) {
                    try {
                        Toast.makeText(appCtx, message, Toast.LENGTH_SHORT).show();
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    private static void dismissInternal() {
        if (sRemoveRunnable != null) {
            sHandler.removeCallbacks(sRemoveRunnable);
            sRemoveRunnable = null;
        }
        if (sView != null && sWm != null) {
            try {
                sWm.removeView(sView);
            } catch (Exception ignored) {}
            sView = null;
            sWm = null;
        }
    }

    private static int dp(Context ctx, int v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }
}