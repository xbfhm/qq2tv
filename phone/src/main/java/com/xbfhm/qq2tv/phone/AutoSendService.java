package com.xbfhm.qq2tv.phone;

import android.accessibilityservice.AccessibilityService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;
import java.util.Locale;

/**
 * 实验功能：无障碍自动填字并点发送（通知不支持直连回复时兜底）。
 */
public class AutoSendService extends AccessibilityService {

    private static final String TAG = "QQ2TV";
    private static volatile AutoSendService inst;

    private final Handler handler = new Handler(Looper.getMainLooper());

    public static boolean isReady() {
        return inst != null;
    }

    public static void sendAsync(final String text, final boolean chatOpened, final Replier.Cb cb) {
        final AutoSendService svc = inst;
        if (svc == null) {
            cb.done(false, "无障碍服务没开启");
            return;
        }
        svc.handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                svc.fillAndSend(text, chatOpened ? 0 : 1, cb);
            }
        }, chatOpened ? 1600 : 2600);
    }

    @Override
    public void onServiceConnected() {
        inst = this;
        Log.i(TAG, "accessibility connected");
    }

    @Override
    public void onDestroy() {
        inst = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 不需要实时事件
    }

    @Override
    public void onInterrupt() {
        // ignore
    }

    private void fillAndSend(final String text, final int attempt, final Replier.Cb cb) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        AccessibilityNodeInfo edit = findEdit(root);
        if (edit == null) {
            if (attempt < 8) {
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        fillAndSend(text, attempt + 1, cb);
                    }
                }, 800);
            } else {
                cb.done(false, "无障碍：没找到输入框（QQ 界面可能改了）");
            }
            return;
        }
        try {
            edit.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            boolean ok = edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            if (!ok) {
                Replier.copy(this, text);
                edit.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            }
        } catch (Throwable t) {
            Log.w(TAG, "setText: " + t);
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                boolean clicked = clickSend(getRootInActiveWindow());
                cb.done(clicked, clicked ? "无障碍：已发送" : "无障碍：字已填入，但没找到发送按钮");
            }
        }, 800);
    }

    private AccessibilityNodeInfo findEdit(AccessibilityNodeInfo node) {
        if (node == null) return null;
        try {
            CharSequence cls = node.getClassName();
            String c = cls == null ? "" : cls.toString();
            if (c.contains("EditText") && node.isEditable()) return node;
            for (int i = 0; i < node.getChildCount(); i++) {
                AccessibilityNodeInfo r = findEdit(node.getChild(i));
                if (r != null) return r;
            }
        } catch (Throwable t) {
            // ignore
        }
        return null;
    }

    private boolean clickSend(AccessibilityNodeInfo node) {
        if (node == null) return false;
        try {
            String text = node.getText() == null ? "" : node.getText().toString();
            String desc = node.getContentDescription() == null ? "" : node.getContentDescription().toString();
            String id = node.getViewIdResourceName() == null ? "" : node.getViewIdResourceName();
            String lowerId = id.toLowerCase(Locale.ROOT);
            boolean looksSend = text.equals("发送") || desc.equals("发送")
                    || lowerId.endsWith("send") || lowerId.contains("send_btn") || lowerId.contains("sendbtn");
            if (looksSend && node.isClickable()) {
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                return true;
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                if (clickSend(node.getChild(i))) return true;
            }
        } catch (Throwable t) {
            // ignore
        }
        return false;
    }
}
