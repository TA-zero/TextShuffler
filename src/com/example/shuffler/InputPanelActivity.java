package com.example.shuffler;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class InputPanelActivity extends Activity {

    private EditText inputEdit;
    private EditText outputEdit;
    private TextView resultLabel;
    private Button modeBtn;
    private boolean updating = false;
    private boolean lastInput = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        getWindow().setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.dimAmount = 0.35f;
        getWindow().setAttributes(lp);

        setContentView(buildUI());

        String prefill = getIntent().getStringExtra("prefill");
        if (prefill != null && !prefill.isEmpty()) {
            updating = true;
            inputEdit.setText(prefill);
            updating = false;
            doUpdate();
        }
    }

    private View buildUI() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(16), dp(20), dp(16));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(20));
        root.setBackground(bg);

        // 标题栏
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("文字打乱器");
        title.setTextSize(16);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.parseColor("#2d5a27"));
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        titleRow.addView(title);

        modeBtn = makeSmallButton(
                MainActivity.currentMode == MainActivity.MODE_MOXI ? "雾溪" : "打乱");
        modeBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));
        modeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleMode(); }
        });
        titleRow.addView(modeBtn);

        root.addView(titleRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 原始文本
        TextView l1 = new TextView(this);
        l1.setText("原始文本");
        l1.setTextSize(12);
        l1.setTypeface(null, Typeface.BOLD);
        l1.setTextColor(Color.parseColor("#7bc87f"));
        LinearLayout.LayoutParams l1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l1Lp.topMargin = dp(10);
        l1.setLayoutParams(l1Lp);
        root.addView(l1);

        inputEdit = makeEdit("输入或粘贴文本...");
        root.addView(inputEdit, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(100)));

        // 结果
        resultLabel = new TextView(this);
        resultLabel.setText(MainActivity.currentMode == MainActivity.MODE_MOXI
                ? "雾溪结果" : "打乱结果");
        resultLabel.setTextSize(12);
        resultLabel.setTypeface(null, Typeface.BOLD);
        resultLabel.setTextColor(Color.parseColor("#7bc87f"));
        LinearLayout.LayoutParams l2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l2Lp.topMargin = dp(10);
        resultLabel.setLayoutParams(l2Lp);
        root.addView(resultLabel);

        outputEdit = makeEdit("结果...");
        root.addView(outputEdit, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(100)));

        // 按钮行
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        rowLp.topMargin = dp(12);
        btnRow.setLayoutParams(rowLp);

        Button copyBtn = makeSmallButton("复制结果");
        copyBtn.setLayoutParams(new LinearLayout.LayoutParams(0, dp(42), 1));
        copyBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String text = outputEdit.getText().toString();
                if (text.isEmpty()) text = inputEdit.getText().toString();
                if (text.isEmpty()) {
                    toast("没有可复制的内容");
                    return;
                }
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("text", text));
                toast("已复制，返回原应用粘贴即可");
            }
        });
        btnRow.addView(copyBtn);

        Button closeBtn = makeSmallButton("关闭");
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, dp(42), 1);
        cLp.leftMargin = dp(8);
        closeBtn.setLayoutParams(cLp);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        btnRow.addView(closeBtn);

        root.addView(btnRow);

        inputEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (updating) return;
                lastInput = true;
                doUpdate();
            }
        });
        outputEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (updating) return;
                lastInput = false;
                doUpdate();
            }
        });

        return root;
    }

    private void toggleMode() {
        if (MainActivity.currentMode == MainActivity.MODE_SHUFFLE) {
            MainActivity.currentMode = MainActivity.MODE_MOXI;
            modeBtn.setText("雾溪");
            resultLabel.setText("雾溪结果");
        } else {
            MainActivity.currentMode = MainActivity.MODE_SHUFFLE;
            modeBtn.setText("打乱");
            resultLabel.setText("打乱结果");
        }
        doUpdate();
        if (MainActivity.modeChangeListener != null) {
            MainActivity.modeChangeListener.run();
        }
    }

    private void doUpdate() {
        updating = true;
        try {
            if (lastInput) {
                String src = inputEdit.getText().toString();
                String result = MainActivity.transformEncode(src);
                if (!result.equals(outputEdit.getText().toString())) {
                    outputEdit.setText(result);
                }
            } else {
                String src = outputEdit.getText().toString();
                String result = MainActivity.transformDecode(src);
                if (!result.equals(inputEdit.getText().toString())) {
                    inputEdit.setText(result);
                }
            }
        } finally {
            updating = false;
        }
    }

    private EditText makeEdit(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(Color.parseColor("#bbbbbb"));
        et.setTextColor(Color.parseColor("#333333"));
        et.setTextSize(14);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setSingleLine(false);
        et.setPadding(dp(10), dp(8), dp(10), dp(8));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#F7F7F7"));
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.parseColor("#E3E3E3"));
        et.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(100));
        lp.topMargin = dp(4);
        et.setLayoutParams(lp);
        return et;
    }

    private Button makeSmallButton(String text) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextSize(13);
        btn.setTextColor(Color.WHITE);
        btn.setAllCaps(false);
        btn.setPadding(dp(12), 0, dp(12), 0);
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#7bc87f"));
        bg.setCornerRadius(dp(14));
        btn.setBackground(bg);
        btn.setStateListAnimator(null);
        return btn;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}