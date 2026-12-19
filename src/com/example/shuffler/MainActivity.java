package com.example.shuffler;

import android.Manifest;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.List;

public class MainActivity extends Activity {

    public static final int MODE_SHUFFLE = 0;
    public static final int MODE_MOXI = 1;
    public static volatile int currentMode = MODE_SHUFFLE;

    public static Runnable modeChangeListener;

    private static final String PREFS_NAME = "shuffler_prefs";
    private static final String KEY_ADB_HINT_COLLAPSED = "adb_hint_collapsed";
    private static final String KEY_HIDE_RECENTS = "hide_recents";

    private EditText inputEdit;
    private EditText outputEdit;
    private TextView outputLabelView;
    private TextView outputHintView;

    private boolean updatingFromCode = false;
    private boolean lastEditedIsInput = true;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingUpdate;

    private AlertDialog settingsDialog;
    private AlertDialog revokeDialog;
    private boolean refreshDialogOnResume = false;

    public static String transformEncode(String input) {
        if (currentMode == MODE_MOXI) return toMoxi(input);
        return TextShuffler.shuffle(input);
    }

    public static String transformDecode(String input) {
        if (currentMode == MODE_MOXI) return fromMoxi(input);
        return TextShuffler.unshuffle(input);
    }

    public static String toMoxi(String input) {
        if (input == null || input.isEmpty()) return "";
        try {
            byte[] utf8 = input.getBytes("UTF-8");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int i = 0;
            while (i < utf8.length) {
                int b = utf8[i] & 0xFF;
                if (b < 0x80) {
                    out.write(b);
                    i++;
                } else if (i + 1 < utf8.length) {
                    int b2 = utf8[i + 1] & 0xFF;
                    if (b2 >= 0x40 && b2 != 0x7F && b2 <= 0xFE) {
                        out.write(b);
                        out.write(b2);
                        i += 2;
                    } else {
                        out.write(b);
                        out.write(0xA1);
                        i++;
                    }
                } else {
                    out.write(b);
                    out.write(0xA1);
                    i++;
                }
            }
            return new String(out.toByteArray(), Charset.forName("GBK"));
        } catch (Exception e) {
            return input;
        }
    }

    public static String fromMoxi(String input) {
        if (input == null || input.isEmpty()) return "";
        try {
            byte[] gbk = input.getBytes(Charset.forName("GBK"));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int i = 0;
            while (i < gbk.length) {
                int b = gbk[i] & 0xFF;
                if (b >= 0x80 && b <= 0xBF && i + 1 < gbk.length
                        && (gbk[i + 1] & 0xFF) == 0xA1) {
                    out.write(b);
                    i += 2;
                } else {
                    out.write(b);
                    i++;
                }
            }
            return new String(out.toByteArray(), Charset.forName("UTF-8"));
        } catch (Exception e) {
            return input;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FloatingWindowService.floatMode = FloatingWindowService.getSavedFloatMode(this);

        setContentView(buildUI());
        if (savedInstanceState != null) {
            currentMode = savedInstanceState.getInt("mode", MODE_SHUFFLE);
            updatingFromCode = true;
            inputEdit.setText(savedInstanceState.getString("input", ""));
            outputEdit.setText(savedInstanceState.getString("output", ""));
            updatingFromCode = false;
        }
        updateModeUI();
        autoEnableAccessibilityIfPossible();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("mode", currentMode);
        outState.putString("input", inputEdit.getText().toString());
        outState.putString("output", outputEdit.getText().toString());
    }

    @Override
    protected void onPause() {
        super.onPause();
        modeChangeListener = null;
        if (settingsDialog != null && settingsDialog.isShowing()) {
            refreshDialogOnResume = true;
            settingsDialog.dismiss();
            settingsDialog = null;
        }
        if (revokeDialog != null && revokeDialog.isShowing()) {
            refreshDialogOnResume = true;
            revokeDialog.dismiss();
            revokeDialog = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        autoEnableAccessibilityIfPossible();
        applyHideRecents(isHideRecentsEnabled());

        modeChangeListener = new Runnable() {
            @Override public void run() {
                updateModeUI();
                if (inputEdit != null && !inputEdit.getText().toString().isEmpty()) {
                    lastEditedIsInput = true;
                    doUpdate();
                }
            }
        };

        if (refreshDialogOnResume) {
            refreshDialogOnResume = false;
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!isFinishing() && (Build.VERSION.SDK_INT < 17 || !isDestroyed())) {
                        showSettingsDialog();
                    }
                }
            }, 150);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (pendingUpdate != null) handler.removeCallbacks(pendingUpdate);
        if (settingsDialog != null && settingsDialog.isShowing()) {
            settingsDialog.dismiss();
        }
        if (revokeDialog != null && revokeDialog.isShowing()) {
            revokeDialog.dismiss();
        }
        modeChangeListener = null;
    }

    private boolean hasWriteSecureSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false;
        return checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void autoEnableAccessibilityIfPossible() {
        if (!hasWriteSecureSettings()) return;
        try {
            String serviceId = getPackageName() + "/"
                    + ShufflerAccessibilityService.class.getName();
            String enabled = Settings.Secure.getString(
                    getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null) enabled = "";

            boolean already = false;
            for (String s : enabled.split(":")) {
                if (s.equalsIgnoreCase(serviceId)
                        || s.contains(ShufflerAccessibilityService.class.getName())) {
                    already = true;
                    break;
                }
            }
            if (!already) {
                String newVal = enabled.isEmpty() ? serviceId : enabled + ":" + serviceId;
                Settings.Secure.putString(
                        getContentResolver(),
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                        newVal);
            }
            Settings.Secure.putInt(
                    getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    1);
        } catch (Exception ignored) {
        }
    }

    private boolean isHideRecentsEnabled() {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        return sp.getBoolean(KEY_HIDE_RECENTS, false);
    }

    private void setHideRecentsEnabled(boolean enabled) {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        sp.edit().putBoolean(KEY_HIDE_RECENTS, enabled).apply();
        applyHideRecents(enabled);
    }

    private void applyHideRecents(boolean enabled) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                List<ActivityManager.AppTask> tasks = am.getAppTasks();
                if (tasks != null) {
                    for (ActivityManager.AppTask task : tasks) {
                        task.setExcludeFromRecents(enabled);
                    }
                }
            }
        }
    }

    private boolean isAdbHintCollapsed() {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        return sp.getBoolean(KEY_ADB_HINT_COLLAPSED, false);
    }

    private void setAdbHintCollapsed(boolean collapsed) {
        SharedPreferences sp = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        sp.edit().putBoolean(KEY_ADB_HINT_COLLAPSED, collapsed).apply();
    }

    private View buildUI() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setBackgroundColor(Color.parseColor("#a8e6a3"));
        header.setPadding(dp(16), 0, dp(16), 0);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        header.addView(makeMenuButton());

        View titlePad = new View(this);
        titlePad.setLayoutParams(new LinearLayout.LayoutParams(dp(12), 0));
        header.addView(titlePad);

        TextView title = new TextView(this);
        title.setText("文字打乱器");
        title.setTextSize(18);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.parseColor("#2d5a27"));
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        header.addView(title);

        Button copyBtn = makeMiniButton("复制");
        copyBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onCopy(); }
        });
        header.addView(copyBtn);

        Button pasteBtn = makeMiniButton("粘贴");
        LinearLayout.LayoutParams pasteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pasteLp.leftMargin = dp(10);
        pasteBtn.setLayoutParams(pasteLp);
        pasteBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onPaste(); }
        });
        header.addView(pasteBtn);

        root.addView(header);

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        main.setPadding(dp(16), dp(16), dp(16), dp(16));
        main.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        main.addView(buildCard("原始文本", true),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(16)));
        main.addView(spacer);

        main.addView(buildCard("打乱结果", false),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        root.addView(main);

        TextView watermark = new TextView(this);
        watermark.setText("作者：TAzero");
        watermark.setTextSize(11);
        watermark.setTextColor(Color.parseColor("#b0b0b0"));
        watermark.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams wmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wmLp.topMargin = dp(2);
        wmLp.bottomMargin = dp(10);
        watermark.setLayoutParams(wmLp);
        root.addView(watermark);

        return root;
    }

    private View makeMenuButton() {
        final View view = new View(this) {
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(Color.parseColor("#2d5a27"));
                p.setStrokeWidth(dp(2));
                p.setStrokeCap(Paint.Cap.ROUND);
                float w = getWidth(), h = getHeight();
                float pad = dp(4), x1 = pad, x2 = w - pad;
                canvas.drawLine(x1, h * 0.28f, x2, h * 0.28f, p);
                canvas.drawLine(x1, h * 0.5f,  x2, h * 0.5f,  p);
                canvas.drawLine(x1, h * 0.72f, x2, h * 0.72f, p);
            }
        };
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(28), dp(28)));
        view.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSettingsDialog(); }
        });
        return view;
    }

    private void updateModeUI() {
        if (outputLabelView != null) {
            outputLabelView.setText("  " + (currentMode == MODE_MOXI ? "雾溪结果" : "打乱结果"));
        }
        if (outputHintView != null) {
            outputHintView.setHint(currentMode == MODE_MOXI
                    ? "雾溪文字将显示在这里..."
                    : "打乱后的文本将显示在这里...");
        }
        FloatingWindowService.refreshButtonText();
    }

    private void showSettingsDialog() {
        if (settingsDialog != null && settingsDialog.isShowing()) {
            settingsDialog.dismiss();
        }

        final boolean hasSecure = hasWriteSecureSettings();
        final boolean accEnabled = isAccessibilityEnabled() || hasSecure;
        final boolean overlayGranted = canDrawOverlay();

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(24), dp(20), dp(24), dp(16));

        GradientDrawable dialogBg = new GradientDrawable();
        dialogBg.setColor(Color.WHITE);
        dialogBg.setCornerRadius(dp(24));
        layout.setBackground(dialogBg);

        TextView title = new TextView(this);
        title.setText("模式与全局设置");
        title.setTextSize(18);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.parseColor("#2d5a27"));
        layout.addView(title);

        TextView modeLabel = new TextView(this);
        modeLabel.setText("转换模式：");
        modeLabel.setTextSize(14);
        modeLabel.setTextColor(Color.parseColor("#666666"));
        LinearLayout.LayoutParams modeLabelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        modeLabelLp.topMargin = dp(14);
        modeLabel.setLayoutParams(modeLabelLp);
        layout.addView(modeLabel);

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(8);
        modeRow.setLayoutParams(rowLp);

        final Button shuffleModeBtn = makeMiniButton(
                currentMode == MODE_SHUFFLE ? "✓ 打乱模式" : "打乱模式");
        shuffleModeBtn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(40), 1));
        shuffleModeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (currentMode != MODE_SHUFFLE) {
                    currentMode = MODE_SHUFFLE;
                    updateModeUI();
                    if (!inputEdit.getText().toString().isEmpty()) {
                        lastEditedIsInput = true;
                        doUpdate();
                    }
                    showSettingsDialog();
                    toast("已切换到打乱模式");
                }
            }
        });
        modeRow.addView(shuffleModeBtn);

        final Button moxiModeBtn = makeMiniButton(
                currentMode == MODE_MOXI ? "✓ 雾溪文字" : "雾溪文字");
        LinearLayout.LayoutParams moxiLp = new LinearLayout.LayoutParams(0, dp(40), 1);
        moxiLp.leftMargin = dp(10);
        moxiModeBtn.setLayoutParams(moxiLp);
        moxiModeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (currentMode != MODE_MOXI) {
                    currentMode = MODE_MOXI;
                    updateModeUI();
                    if (!inputEdit.getText().toString().isEmpty()) {
                        lastEditedIsInput = true;
                        doUpdate();
                    }
                    showSettingsDialog();
                    toast("已切换到雾溪文字");
                }
            }
        });
        modeRow.addView(moxiModeBtn);
        layout.addView(modeRow);

        if (!hasSecure) {
            final String grantCmd = "adb shell pm grant " + getPackageName()
                    + " android.permission.WRITE_SECURE_SETTINGS";

            final LinearLayout adbBox = new LinearLayout(this);
            adbBox.setOrientation(LinearLayout.HORIZONTAL);
            adbBox.setGravity(Gravity.CENTER_VERTICAL);

            GradientDrawable adbBg = new GradientDrawable();
            adbBg.setColor(Color.parseColor("#F2F2F2"));
            adbBg.setCornerRadius(dp(12));
            adbBox.setBackground(adbBg);
            adbBox.setPadding(dp(12), dp(10), dp(8), dp(10));

            LinearLayout.LayoutParams adbBoxLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            adbBoxLp.topMargin = dp(14);
            adbBox.setLayoutParams(adbBoxLp);

            TextView adbText = new TextView(this);
            adbText.setText("想要永久设置无障碍？\n请执行 " + grantCmd);
            adbText.setTextSize(11);
            adbText.setTextColor(Color.parseColor("#666666"));
            adbText.setLineSpacing(dp(2), 1f);
            adbText.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            adbBox.addView(adbText);

            LinearLayout btnColumn = new LinearLayout(this);
            btnColumn.setOrientation(LinearLayout.VERTICAL);
            btnColumn.setGravity(Gravity.CENTER_VERTICAL);

            final Button copyCmdBtn = new Button(this);
            copyCmdBtn.setText("复制");
            copyCmdBtn.setTextSize(11);
            copyCmdBtn.setTextColor(Color.parseColor("#777777"));
            copyCmdBtn.setAllCaps(false);
            copyCmdBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
            copyCmdBtn.setMinWidth(0); copyCmdBtn.setMinimumWidth(0);
            copyCmdBtn.setMinHeight(0); copyCmdBtn.setMinimumHeight(0);
            GradientDrawable copyBg = new GradientDrawable();
            copyBg.setColor(Color.parseColor("#E0E0E0"));
            copyBg.setCornerRadius(dp(8));
            copyCmdBtn.setBackground(copyBg);
            copyCmdBtn.setStateListAnimator(null);
            copyCmdBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("cmd", grantCmd));
                    toast("已复制授权命令");
                }
            });
            btnColumn.addView(copyCmdBtn);

            final Button hideBtn = new Button(this);
            hideBtn.setText("隐藏");
            hideBtn.setTextSize(11);
            hideBtn.setTextColor(Color.parseColor("#777777"));
            hideBtn.setAllCaps(false);
            hideBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
            hideBtn.setMinWidth(0); hideBtn.setMinimumWidth(0);
            hideBtn.setMinHeight(0); hideBtn.setMinimumHeight(0);
            GradientDrawable hideBg = new GradientDrawable();
            hideBg.setColor(Color.parseColor("#E0E0E0"));
            hideBg.setCornerRadius(dp(8));
            hideBtn.setBackground(hideBg);
            hideBtn.setStateListAnimator(null);
            LinearLayout.LayoutParams hideLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hideLp.topMargin = dp(6);
            hideBtn.setLayoutParams(hideLp);
            btnColumn.addView(hideBtn);

            adbBox.addView(btnColumn);

            final View collapsedBar = new View(this);
            GradientDrawable barBg = new GradientDrawable();
            barBg.setColor(Color.parseColor("#D8D8D8"));
            barBg.setCornerRadius(dp(3));
            collapsedBar.setBackground(barBg);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
            barLp.topMargin = dp(12);
            collapsedBar.setLayoutParams(barLp);

            boolean collapsed = isAdbHintCollapsed();
            adbBox.setVisibility(collapsed ? View.GONE : View.VISIBLE);
            collapsedBar.setVisibility(collapsed ? View.VISIBLE : View.GONE);

            hideBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    setAdbHintCollapsed(true);
                    adbBox.setVisibility(View.GONE);
                    collapsedBar.setVisibility(View.VISIBLE);
                }
            });
            collapsedBar.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    setAdbHintCollapsed(false);
                    collapsedBar.setVisibility(View.GONE);
                    adbBox.setVisibility(View.VISIBLE);
                }
            });

            layout.addView(adbBox);
            layout.addView(collapsedBar);
        }

        TextView accText = new TextView(this);
        if (hasSecure) {
            accText.setText("① 无障碍服务：✓ 已永久开启");
        } else {
            accText.setText("① 无障碍服务：" + (accEnabled ? "✓ 已开启" : "✗ 未开启"));
        }
        accText.setTextSize(14);
        accText.setTextColor(accEnabled
                ? Color.parseColor("#4caf50") : Color.parseColor("#d32f2f"));
        LinearLayout.LayoutParams accTextLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        accTextLp.topMargin = dp(16);
        accText.setLayoutParams(accTextLp);
        layout.addView(accText);

        Button accBtn;
        if (hasSecure) {
            accBtn = makeMiniButton("撤销");
            accBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    showRevokeSecureSettingsDialog();
                }
            });
        } else if (accEnabled) {
            accBtn = makeMiniButton("已开启");
            accBtn.setEnabled(false);
        } else {
            accBtn = makeMiniButton("去开启");
            accBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    refreshDialogOnResume = true;
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                }
            });
        }
        LinearLayout.LayoutParams accBtnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        accBtnLp.topMargin = dp(8);
        accBtn.setLayoutParams(accBtnLp);
        layout.addView(accBtn);

        TextView overlayText = new TextView(this);
        overlayText.setText("② 悬浮窗权限：" + (overlayGranted ? "✓ 已授予" : "✗ 未授予"));
        overlayText.setTextSize(14);
        overlayText.setTextColor(overlayGranted
                ? Color.parseColor("#4caf50") : Color.parseColor("#d32f2f"));
        LinearLayout.LayoutParams overlayTextLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        overlayTextLp.topMargin = dp(16);
        overlayText.setLayoutParams(overlayTextLp);
        layout.addView(overlayText);

        Button overlayBtn = makeMiniButton(overlayGranted ? "已授予" : "去授予");
        overlayBtn.setEnabled(!overlayGranted);
        overlayBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    refreshDialogOnResume = true;
                    startActivity(new Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                }
            }
        });
        LinearLayout.LayoutParams overlayBtnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        overlayBtnLp.topMargin = dp(8);
        overlayBtn.setLayoutParams(overlayBtnLp);
        layout.addView(overlayBtn);

        final boolean floatingRunning = FloatingWindowService.isRunning;
        final Button startBtn = makeMiniButton(floatingRunning ? "关闭悬浮窗" : "启动悬浮窗");
        startBtn.setEnabled(accEnabled && overlayGranted);
        startBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (FloatingWindowService.isRunning) {
                    stopService(new Intent(MainActivity.this, FloatingWindowService.class));
                    FloatingWindowService.isRunning = false;
                    startBtn.setText("启动悬浮窗");
                    toast("悬浮窗已关闭");
                } else {
                    startService(new Intent(MainActivity.this, FloatingWindowService.class));
                    FloatingWindowService.isRunning = true;
                    startBtn.setText("关闭悬浮窗");
                    toast("悬浮窗已启动");
                }
            }
        });
        LinearLayout.LayoutParams startBtnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        startBtnLp.topMargin = dp(10);
        startBtn.setLayoutParams(startBtnLp);
        layout.addView(startBtn);

        // ---- 灰色分隔线 ----
        View divider = new View(this);
        GradientDrawable divBg = new GradientDrawable();
        divBg.setColor(Color.parseColor("#E4E4E4"));
        divider.setBackground(divBg);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divLp.topMargin = dp(16);
        divLp.bottomMargin = dp(12);
        divider.setLayoutParams(divLp);
        layout.addView(divider);

        // ---- 悬浮窗模式选择 ----
        TextView floatModeLabel = new TextView(this);
        floatModeLabel.setText("悬浮窗模式：");
        floatModeLabel.setTextSize(14);
        floatModeLabel.setTextColor(Color.parseColor("#666666"));
        layout.addView(floatModeLabel);

        LinearLayout floatModeRow = new LinearLayout(this);
        floatModeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams fmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fmLp.topMargin = dp(8);
        floatModeRow.setLayoutParams(fmLp);

        final Button classicModeBtn = makeMiniButton(
                FloatingWindowService.floatMode == FloatingWindowService.FLOAT_MODE_CLASSIC
                        ? "✓ 经典模式" : "经典模式");
        classicModeBtn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(40), 1));
        classicModeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (FloatingWindowService.floatMode != FloatingWindowService.FLOAT_MODE_CLASSIC) {
                    FloatingWindowService.setFloatMode(MainActivity.this,
                            FloatingWindowService.FLOAT_MODE_CLASSIC);
                    showSettingsDialog();
                    toast("已切换到经典模式");
                }
            }
        });
        floatModeRow.addView(classicModeBtn);

        final Button compatModeBtn = makeMiniButton(
                FloatingWindowService.floatMode == FloatingWindowService.FLOAT_MODE_COMPAT
                        ? "✓ 兼容模式" : "兼容模式");
        LinearLayout.LayoutParams compatLp = new LinearLayout.LayoutParams(0, dp(40), 1);
        compatLp.leftMargin = dp(10);
        compatModeBtn.setLayoutParams(compatLp);
        compatModeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (FloatingWindowService.floatMode != FloatingWindowService.FLOAT_MODE_COMPAT) {
                    FloatingWindowService.setFloatMode(MainActivity.this,
                            FloatingWindowService.FLOAT_MODE_COMPAT);
                    showSettingsDialog();
                    toast("已切换到兼容模式");
                }
            }
        });
        floatModeRow.addView(compatModeBtn);
        layout.addView(floatModeRow);

        // ---- 隐藏后台卡片（开关） ----
        final boolean hideRecentsState = isHideRecentsEnabled();
        final Button hideTaskBtn = makeMiniButton(
                hideRecentsState ? "已隐藏后台卡片" : "隐藏后台卡片");
        hideTaskBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean newState = !isHideRecentsEnabled();
                setHideRecentsEnabled(newState);
                hideTaskBtn.setText(newState ? "已隐藏后台卡片" : "隐藏后台卡片");
                toast(newState ? "已隐藏后台卡片" : "已取消隐藏后台卡片");
            }
        });
        LinearLayout.LayoutParams hideTaskLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        hideTaskLp.topMargin = dp(12);
        hideTaskBtn.setLayoutParams(hideTaskLp);
        layout.addView(hideTaskBtn);

        Button closeBtn = makeMiniButton("关闭");
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (settingsDialog != null) settingsDialog.dismiss();
            }
        });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        closeLp.topMargin = dp(16);
        closeBtn.setLayoutParams(closeLp);
        layout.addView(closeBtn);

        settingsDialog = new AlertDialog.Builder(this)
                .setView(layout)
                .create();
        settingsDialog.show();

        Window window = settingsDialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(dp(320), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void showRevokeSecureSettingsDialog() {
        if (revokeDialog != null && revokeDialog.isShowing()) {
            revokeDialog.dismiss();
        }

        final String cmd = "adb shell pm revoke " + getPackageName()
                + " android.permission.WRITE_SECURE_SETTINGS";

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(24), dp(20), dp(24), dp(16));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(24));
        layout.setBackground(bg);

        TextView title = new TextView(this);
        title.setText("撤销永久无障碍权限");
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.parseColor("#2d5a27"));
        layout.addView(title);

        TextView msg = new TextView(this);
        msg.setText("在电脑终端执行以下命令，即可撤销 WRITE_SECURE_SETTINGS 权限：\n\n" + cmd);
        msg.setTextSize(13);
        msg.setTextColor(Color.parseColor("#666666"));
        msg.setTextIsSelectable(true);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        msgLp.topMargin = dp(12);
        msg.setLayoutParams(msgLp);
        layout.addView(msg);

        Button copyCmdBtn = makeMiniButton("复制撤销指令");
        copyCmdBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("cmd", cmd));
                toast("已复制撤销指令");
            }
        });
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        copyLp.topMargin = dp(16);
        copyCmdBtn.setLayoutParams(copyLp);
        layout.addView(copyCmdBtn);

        Button closeBtn = makeMiniButton("关闭");
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (revokeDialog != null) revokeDialog.dismiss();
            }
        });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        closeLp.topMargin = dp(10);
        closeBtn.setLayoutParams(closeLp);
        layout.addView(closeBtn);

        revokeDialog = new AlertDialog.Builder(this).setView(layout).create();
        revokeDialog.show();
        Window window = revokeDialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private boolean isAccessibilityEnabled() {
        if (ShufflerAccessibilityService.getInstance() != null) return true;

        AccessibilityManager am = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        if (am != null) {
            List<AccessibilityServiceInfo> list = am.getEnabledAccessibilityServiceList(
                    AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
            if (list != null) {
                for (AccessibilityServiceInfo info : list) {
                    if (info.getResolveInfo().serviceInfo.packageName.equals(getPackageName())) {
                        return true;
                    }
                }
            }
        }

        try {
            String enabled = Settings.Secure.getString(
                    getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled != null && enabled.contains(getPackageName() + "/")) {
                return true;
            }
        } catch (Exception ignored) {}

        return false;
    }

    private boolean canDrawOverlay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return Settings.canDrawOverlays(this);
        }
        return true;
    }

    private View buildCard(String label, final boolean isInput) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(20));
        card.setBackground(bg);
        card.setElevation(dp(2));

        LinearLayout labelRow = new LinearLayout(this);
        labelRow.setOrientation(LinearLayout.HORIZONTAL);
        labelRow.setGravity(Gravity.CENTER_VERTICAL);

        View bar = new View(this);
        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(Color.parseColor("#7bc87f"));
        barBg.setCornerRadius(dp(2));
        bar.setBackground(barBg);
        bar.setLayoutParams(new LinearLayout.LayoutParams(dp(4), dp(16)));
        labelRow.addView(bar);

        TextView labelView = new TextView(this);
        labelView.setText("  " + label);
        labelView.setTextSize(14);
        labelView.setTypeface(null, Typeface.BOLD);
        labelView.setTextColor(Color.parseColor("#7bc87f"));
        labelRow.addView(labelView);
        card.addView(labelRow);

        if (!isInput) outputLabelView = labelView;

        EditText edit = new EditText(this);
        edit.setBackground(null);
        edit.setTextSize(16);
        edit.setTextColor(Color.parseColor("#333333"));
        edit.setHintTextColor(Color.parseColor("#bbbbbb"));
        edit.setHint(isInput ? "点击此处输入或粘贴文本..." : "打乱后的文本将显示在这里...");
        edit.setGravity(Gravity.TOP | Gravity.START);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        edit.setSingleLine(false);
        edit.setMinLines(3);
        edit.setPadding(0, dp(12), 0, 0);
        edit.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        card.addView(edit);

        if (isInput) inputEdit = edit;
        else {
            outputEdit = edit;
            outputHintView = edit;
        }

        edit.addTextChangedListener(new SimpleWatcher(isInput));
        return card;
    }

    private class SimpleWatcher implements TextWatcher {
        private final boolean isInput;
        SimpleWatcher(boolean isInput) { this.isInput = isInput; }
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
        @Override public void afterTextChanged(Editable s) {
            if (updatingFromCode) return;
            lastEditedIsInput = isInput;
            scheduleUpdate();
        }
    }

    private void scheduleUpdate() {
        if (pendingUpdate != null) handler.removeCallbacks(pendingUpdate);
        pendingUpdate = new Runnable() { @Override public void run() { doUpdate(); } };
        handler.postDelayed(pendingUpdate, 300);
    }

    private void doUpdate() {
        if (lastEditedIsInput) {
            String src = inputEdit.getText().toString();
            String result = transformEncode(src);
            updatingFromCode = true;
            if (!result.equals(outputEdit.getText().toString())) outputEdit.setText(result);
            updatingFromCode = false;
        } else {
            String src = outputEdit.getText().toString();
            String result = transformDecode(src);
            updatingFromCode = true;
            if (!result.equals(inputEdit.getText().toString())) inputEdit.setText(result);
            updatingFromCode = false;
        }
    }

    private void onCopy() {
        String text = outputEdit.getText().toString();
        if (text.isEmpty()) text = inputEdit.getText().toString();
        if (text.isEmpty()) { toast("没有可复制的内容"); return; }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("text", text));
        toast("已复制到剪贴板");
    }

    private void onPaste() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (!cm.hasPrimaryClip()) { toast("剪贴板为空"); return; }
        ClipData cd = cm.getPrimaryClip();
        if (cd == null || cd.getItemCount() == 0) { toast("剪贴板为空"); return; }
        CharSequence text = cd.getItemAt(0).coerceToText(this);
        if (text == null) { toast("剪贴板为空"); return; }

        updatingFromCode = true;
        inputEdit.setText(text.toString());
        updatingFromCode = false;
        lastEditedIsInput = true;
        doUpdate();
        toast("已粘贴文本");
    }

    private void toast(String msg) {
        FloatingToast.show(this, msg);
    }

    private Button makeMiniButton(String text) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextSize(13);
        btn.setTextColor(Color.WHITE);
        btn.setAllCaps(false);
        btn.setPadding(dp(16), dp(6), dp(16), dp(6));
        btn.setMinWidth(0); btn.setMinimumWidth(0);
        btn.setMinHeight(0); btn.setMinimumHeight(0);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#7bc87f"));
        bg.setCornerRadius(dp(20));
        Drawable ripple = new RippleDrawable(
                ColorStateList.valueOf(Color.parseColor("#40000000")), bg, null);
        btn.setBackground(ripple);
        btn.setBackgroundTintList(null);
        btn.setStateListAnimator(null);
        return btn;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}