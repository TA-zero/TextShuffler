package com.example.shuffler;

import android.accessibilityservice.AccessibilityService;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;

public class ShufflerAccessibilityService extends AccessibilityService {

    private static ShufflerAccessibilityService instance;
    private AccessibilityNodeInfo lastEdit;

    @Override
    public void onServiceConnected() {
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_VIEW_FOCUSED
                || type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            AccessibilityNodeInfo source = event.getSource();
            if (source != null && isUsableEdit(source)) {
                lastEdit = source;
            }
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        instance = null;
        lastEdit = null;
        super.onDestroy();
    }

    public static ShufflerAccessibilityService getInstance() {
        return instance;
    }

    public String shuffleCurrentEditText() {
        return transformCurrentEditText(true);
    }

    public String unshuffleCurrentEditText() {
        return transformCurrentEditText(false);
    }

    /**
     * @param encode true = 正向转换（打乱 / 雾溪文字）
     *               false = 逆向还原
     * 返回 null 表示成功，否则返回错误原因
     */
    public String transformCurrentEditText(boolean encode) {
        AccessibilityNodeInfo edit = findBestEditable();
        if (edit == null) {
            return "找不到可编辑的输入框";
        }

        CharSequence text = edit.getText();
        if (text == null) {
            return "该控件不暴露文本，可能是自绘编辑器";
        }

        String src = text.toString();
        if (src.isEmpty()) {
            return null;
        }

        String result = encode
                ? MainActivity.transformEncode(src)
                : MainActivity.transformDecode(src);

        if (result == null || result.equals(src)) {
            return null;
        }

        Bundle args = new Bundle();
        args.putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                result);

        boolean ok = edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        if (!ok) {
            edit.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            ok = edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        }
        if (!ok) {
            return "该输入框拒绝无障碍写入";
        }
        return null;
    }

    private AccessibilityNodeInfo findBestEditable() {
        AccessibilityNodeInfo fallback = null;

        // 1. 遍历所有窗口
        List<AccessibilityWindowInfo> windows = getWindows();
        if (windows != null) {
            for (AccessibilityWindowInfo w : windows) {
                if (w == null) continue;
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null) continue;

                AccessibilityNodeInfo focus =
                        root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                if (isUsableEdit(focus)) {
                    lastEdit = focus;
                    return focus;
                }

                if (fallback == null) {
                    AccessibilityNodeInfo found = findEditableInTree(root);
                    if (found != null) fallback = found;
                }
            }
        }

        // 2. 当前活动窗口
        AccessibilityNodeInfo activeRoot = getRootInActiveWindow();
        if (activeRoot != null) {
            AccessibilityNodeInfo focus =
                    activeRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (isUsableEdit(focus)) {
                lastEdit = focus;
                return focus;
            }

            if (fallback == null) {
                AccessibilityNodeInfo found = findEditableInTree(activeRoot);
                if (found != null) fallback = found;
            }
        }

        // 3. 上次缓存的输入框
        if (isUsableEdit(lastEdit)) {
            return lastEdit;
        }

        return fallback;
    }

    private AccessibilityNodeInfo findEditableInTree(AccessibilityNodeInfo root) {
        if (root == null) return null;
        if (isUsableEdit(root)) return root;

        int count = root.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = root.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo result = findEditableInTree(child);
            if (result != null) return result;
        }
        return null;
    }

    private boolean isUsableEdit(AccessibilityNodeInfo n) {
        if (n == null) return false;

        try {
            n.refresh();
        } catch (Exception ignored) {
        }

        boolean hasSetText = false;
        List<AccessibilityNodeInfo.AccessibilityAction> actions = n.getActionList();
        if (actions != null) {
            for (AccessibilityNodeInfo.AccessibilityAction action : actions) {
                if (action != null
                        && action.getId() == AccessibilityNodeInfo.ACTION_SET_TEXT) {
                    hasSetText = true;
                    break;
                }
            }
        }
        if (!hasSetText) return false;

        CharSequence cls = n.getClassName();
        String className = cls == null ? "" : cls.toString();

        if (className.contains("EditText")
                || className.contains("AutoCompleteTextView")
                || className.contains("SearchAutoComplete")) {
            return true;
        }

        if (n.isEditable()) return true;

        CharSequence text = n.getText();
        return text != null && text.length() > 0;
    }
}