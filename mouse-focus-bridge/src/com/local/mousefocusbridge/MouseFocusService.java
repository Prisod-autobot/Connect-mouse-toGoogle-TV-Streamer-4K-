package com.local.mousefocusbridge;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class MouseFocusService extends AccessibilityService {
    private static final String TAG = "MouseFocusBridge";
    private static final Set<String> TARGET_PACKAGES = new HashSet<>(Arrays.asList(
            "com.doonung.dtv",
            "com.google.android.youtube.tv"
    ));
    private static final long HOVER_THROTTLE_MS = 90;
    private static final long CLICK_DEDUPE_MS = 300;
    private static final long YOUTUBE_DIRECTION_COOLDOWN_MS = 230;
    private static final float YOUTUBE_DIRECTION_THRESHOLD_PX = 135f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private String activePackage = "";
    private boolean capturing;
    private boolean horizontalWheel;
    private long lastHoverTime;
    private long lastClickTime;
    private float pointerX;
    private float pointerY;
    private boolean youtubePointerInitialized;
    private float youtubeAnchorX;
    private float youtubeAnchorY;
    private long lastYoutubeDirectionTime;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && root.getPackageName() != null) {
            activePackage = root.getPackageName().toString();
        }
        updateCapture();
        Log.i(TAG, "service connected; active=" + activePackage + " capture=" + capturing);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getPackageName() != null) {
            String nextPackage = event.getPackageName().toString();
            if (!nextPackage.equals(activePackage)) {
                activePackage = nextPackage;
                updateCapture();
            }
        }
    }

    @Override
    public void onInterrupt() {
        Log.i(TAG, "service interrupted");
    }

    @Override
    public void onMotionEvent(MotionEvent event) {
        if (!capturing) {
            return;
        }

        if ((event.getSource() & InputDevice.SOURCE_CLASS_POINTER) != 0) {
            pointerX = event.getX();
            pointerY = event.getY();
        }

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_MOVE:
            case MotionEvent.ACTION_MOVE:
                handleHover();
                break;
            case MotionEvent.ACTION_SCROLL:
                handleScroll(event);
                break;
            case MotionEvent.ACTION_BUTTON_PRESS:
                handleButton(event.getActionButton());
                break;
            case MotionEvent.ACTION_DOWN:
                if ((event.getButtonState() & MotionEvent.BUTTON_PRIMARY) != 0) {
                    handleButton(MotionEvent.BUTTON_PRIMARY);
                }
                break;
            default:
                break;
        }
    }

    private void updateCapture() {
        boolean shouldCapture = TARGET_PACKAGES.contains(activePackage);
        if (capturing == shouldCapture) {
            return;
        }
        capturing = shouldCapture;
        youtubePointerInitialized = false;
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) {
            return;
        }
        int sources = capturing
                ? InputDevice.SOURCE_MOUSE | InputDevice.SOURCE_MOUSE_RELATIVE
                : 0;
        info.setMotionEventSources(sources);
        setServiceInfo(info);
        Log.i(TAG, "capture=" + capturing + " package=" + activePackage + " sources=" + sources);
    }

    private void handleHover() {
        if ("com.google.android.youtube.tv".equals(activePackage)) {
            handleYoutubePointerDirection();
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastHoverTime < HOVER_THROTTLE_MS) {
            return;
        }
        lastHoverTime = now;
        AccessibilityNodeInfo node = findBestNodeAt(pointerX, pointerY);
        if (node != null) {
            focus(node);
        }
    }

    private void handleScroll(MotionEvent event) {
        float vertical = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
        float horizontal = event.getAxisValue(MotionEvent.AXIS_HSCROLL);
        float amount = Math.abs(horizontal) > Math.abs(vertical) ? horizontal : vertical;
        if (amount == 0f) {
            return;
        }
        int direction;
        if (horizontalWheel) {
            direction = amount > 0 ? View.FOCUS_LEFT : View.FOCUS_RIGHT;
        } else {
            direction = amount > 0 ? View.FOCUS_UP : View.FOCUS_DOWN;
        }
        if ("com.google.android.youtube.tv".equals(activePackage)) {
            requestShellKey(keyCodeForDirection(direction), "youtube-wheel");
            return;
        }
        moveFocus(direction);
    }

    private synchronized void handleButton(int button) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastClickTime < CLICK_DEDUPE_MS) {
            return;
        }
        lastClickTime = now;

        if (button == MotionEvent.BUTTON_SECONDARY) {
            performGlobalAction(GLOBAL_ACTION_BACK);
            return;
        }
        if (button == MotionEvent.BUTTON_TERTIARY) {
            horizontalWheel = !horizontalWheel;
            Toast.makeText(this,
                    horizontalWheel ? "ล้อเมาส์: ซ้าย/ขวา" : "ล้อเมาส์: ขึ้น/ลง",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (button != MotionEvent.BUTTON_PRIMARY) {
            return;
        }

        if ("com.google.android.youtube.tv".equals(activePackage)) {
            requestShellKey(23, "youtube-primary");
            return;
        }

        AccessibilityNodeInfo node = findBestNodeAt(pointerX, pointerY);
        if (node == null) {
            dispatchTap(pointerX, pointerY, "no-node");
            return;
        }

        focus(node);
        boolean clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        Log.i(TAG, "primary node=" + describe(node) + " actionClick=" + clicked);
        if (!clicked) {
            final float x = pointerX;
            final float y = pointerY;
            handler.postDelayed(() -> {
                AccessibilityNodeInfo fresh = findBestNodeAt(x, y);
                boolean retry = fresh != null
                        && fresh.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                Log.i(TAG, "retry actionClick=" + retry + " at=" + x + "," + y);
                if (!retry) {
                    requestShellKey(23, "action-click-failed");
                    dispatchTap(x, y, "action-click-failed");
                }
            }, 100);
        }
    }

    private void moveFocus(int direction) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return;
        }
        AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focused == null) {
            focused = root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY);
        }
        AccessibilityNodeInfo next = focused == null ? null : focused.focusSearch(direction);
        if (next != null) {
            boolean result = focus(next);
            Rect bounds = new Rect();
            next.getBoundsInScreen(bounds);
            pointerX = bounds.exactCenterX();
            pointerY = bounds.exactCenterY();
            Log.i(TAG, "moveFocus direction=" + direction + " result=" + result + " next=" + describe(next));
        } else {
            requestShellKey(keyCodeForDirection(direction), "focus-search-failed");
            Log.i(TAG, "moveFocus direction=" + direction + " no target");
        }
    }

    private void handleYoutubePointerDirection() {
        if (!youtubePointerInitialized) {
            youtubePointerInitialized = true;
            youtubeAnchorX = pointerX;
            youtubeAnchorY = pointerY;
            return;
        }

        float dx = pointerX - youtubeAnchorX;
        float dy = pointerY - youtubeAnchorY;
        if (Math.max(Math.abs(dx), Math.abs(dy)) < YOUTUBE_DIRECTION_THRESHOLD_PX) {
            return;
        }

        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastYoutubeDirectionTime < YOUTUBE_DIRECTION_COOLDOWN_MS) {
            return;
        }
        lastYoutubeDirectionTime = now;
        youtubeAnchorX = pointerX;
        youtubeAnchorY = pointerY;

        int keyCode;
        if (Math.abs(dx) >= Math.abs(dy)) {
            keyCode = dx < 0 ? 21 : 22;
        } else {
            keyCode = dy < 0 ? 19 : 20;
        }
        requestShellKey(keyCode, "youtube-pointer");
    }

    private int keyCodeForDirection(int direction) {
        return direction == View.FOCUS_UP ? 19
                : direction == View.FOCUS_DOWN ? 20
                : direction == View.FOCUS_LEFT ? 21 : 22;
    }

    private void requestShellKey(int keyCode, String reason) {
        Log.i(TAG, "SHELL_KEY keycode=" + keyCode + " package=" + activePackage + " reason=" + reason);
    }

    private boolean focus(AccessibilityNodeInfo node) {
        boolean input = node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        boolean accessibility = node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
        return input || accessibility;
    }

    private AccessibilityNodeInfo findBestNodeAt(float x, float y) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return null;
        }
        Candidate candidate = new Candidate();
        findBestNodeAt(root, Math.round(x), Math.round(y), 0, candidate);
        return candidate.node;
    }

    private void findBestNodeAt(AccessibilityNodeInfo node, int x, int y, int depth, Candidate best) {
        if (node == null || depth > 40 || !node.isVisibleToUser()) {
            return;
        }
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (!bounds.contains(x, y)) {
            return;
        }

        if (node.isFocusable() || node.isClickable()) {
            long area = Math.max(1L, (long) bounds.width() * bounds.height());
            if (best.node == null || area < best.area || (area == best.area && depth > best.depth)) {
                best.node = node;
                best.area = area;
                best.depth = depth;
            }
        }

        for (int i = 0; i < node.getChildCount(); i++) {
            findBestNodeAt(node.getChild(i), x, y, depth + 1, best);
        }
    }

    private void dispatchTap(float x, float y, String reason) {
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, 40);
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
        boolean accepted = dispatchGesture(gesture, null, null);
        Log.i(TAG, "dispatchTap reason=" + reason + " accepted=" + accepted + " at=" + x + "," + y);
    }

    private String describe(AccessibilityNodeInfo node) {
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        return "class=" + node.getClassName()
                + " clickable=" + node.isClickable()
                + " focusable=" + node.isFocusable()
                + " bounds=" + bounds;
    }

    private static final class Candidate {
        AccessibilityNodeInfo node;
        long area = Long.MAX_VALUE;
        int depth = -1;
    }
}
