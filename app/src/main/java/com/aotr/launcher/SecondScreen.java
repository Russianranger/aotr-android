package com.aotr.launcher;

import android.app.Presentation;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.view.Display;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.winlator.R;
import com.winlator.XServerDisplayActivity;
import com.winlator.widget.TouchpadView;
import com.winlator.xserver.XKeycode;
import com.winlator.xserver.XServer;

/** A touchpad with a few game buttons on the second screen of devices such as the Ayn Thor. */
final class SecondScreen extends Presentation {
    private final XServer xServer;

    private SecondScreen(Context context, Display display, XServer xServer) {
        super(context, display, R.style.LauncherTheme);
        this.xServer = xServer;
    }

    /** Null if there is no second screen, or if the game isn't ready for one. */
    static SecondScreen open(XServerDisplayActivity activity) {
        Display display = find(activity);
        if (display == null || activity.getXServer() == null) return null;
        SecondScreen screen = new SecondScreen(activity, display, activity.getXServer());
        try {
            screen.show();
            return screen;
        }
        catch (WindowManager.InvalidDisplayException e) {
            return null;
        }
    }

    /** The first display besides the main one that is meant for extra content. */
    static Display find(Context context) {
        DisplayManager manager = (DisplayManager)context.getSystemService(Context.DISPLAY_SERVICE);
        for (Display display : manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            // Some devices list an internal display under this name that can't be seen
            if (display.getDisplayId() != Display.DEFAULT_DISPLAY && !display.getName().equals("HiddenDisplay")) return display;
        }
        return null;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Touching a window that can take the focus would move the controller's input to this screen
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        getWindow().setFlags(flags, flags);
        setContentView(R.layout.launcher_second_screen);

        FrameLayout touchpad = findViewById(R.id.launcher_touchpad);
        touchpad.addView(new TouchpadView(getContext(), xServer, false));

        holdKey(R.id.launcher_key_menu, XKeycode.KEY_ESC);
        holdKey(R.id.launcher_key_army, XKeycode.KEY_Q);
        holdKey(R.id.launcher_key_builder, XKeycode.KEY_B);
        holdKey(R.id.launcher_key_zoom_out, XKeycode.KEY_KP_2);
        holdKey(R.id.launcher_key_zoom_in, XKeycode.KEY_KP_8);
    }

    /** Keeps the key down for as long as the button is held, like a real key. */
    private void holdKey(int button, XKeycode key) {
        findViewById(button).setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.setPressed(true);
                    xServer.injectKeyPress(key);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.setPressed(false);
                    xServer.injectKeyRelease(key);
                    break;
            }
            return true;
        });
    }
}
