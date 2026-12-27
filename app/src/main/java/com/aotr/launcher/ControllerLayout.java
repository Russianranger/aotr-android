package com.aotr.launcher;

import android.content.Context;
import android.view.KeyEvent;

import com.winlator.inputcontrols.Binding;
import com.winlator.inputcontrols.ControlsProfile;
import com.winlator.inputcontrols.ExternalController;
import com.winlator.inputcontrols.ExternalControllerBinding;
import com.winlator.inputcontrols.InputControlsManager;

/**
 * The default controller layout. It is saved as an ordinary Winlator profile, so players can change
 * it under Input Controls, and we never overwrite a controller that already has buttons set.
 */
final class ControllerLayout {
    private static final String PROFILE_NAME = "Age of the Ring";

    private ControllerLayout() {}

    /** Gives every connected controller the layout, and returns the profile's id. */
    static int apply(Context context) {
        InputControlsManager manager = new InputControlsManager(context);
        ControlsProfile profile = null;
        for (ControlsProfile existing : manager.getProfiles()) {
            if (PROFILE_NAME.equals(existing.getName())) profile = existing;
        }
        if (profile == null) profile = manager.createProfile(PROFILE_NAME);

        boolean changed = false;
        for (ExternalController connected : ExternalController.getControllers()) {
            ExternalController controller = profile.addController(connected.getId());
            if (controller == null || controller.getControllerBindingCount() > 0) continue;
            bindAll(controller);
            changed = true;
        }
        if (changed) profile.save();
        return profile.id;
    }

    static boolean exists(Context context, String profileId) {
        if (profileId.isEmpty()) return false;
        return new InputControlsManager(context).getProfile(Integer.parseInt(profileId)) != null;
    }

    private static void bindAll(ExternalController controller) {
        // Left stick: the pointer. In Winlator's names, "negative" is down for the vertical axes.
        bind(controller, ExternalControllerBinding.AXIS_X_NEGATIVE, Binding.MOUSE_MOVE_LEFT);
        bind(controller, ExternalControllerBinding.AXIS_X_POSITIVE, Binding.MOUSE_MOVE_RIGHT);
        bind(controller, ExternalControllerBinding.AXIS_Y_NEGATIVE, Binding.MOUSE_MOVE_DOWN);
        bind(controller, ExternalControllerBinding.AXIS_Y_POSITIVE, Binding.MOUSE_MOVE_UP);

        // Right stick: move the view
        bind(controller, ExternalControllerBinding.AXIS_Z_NEGATIVE, Binding.KEY_LEFT);
        bind(controller, ExternalControllerBinding.AXIS_Z_POSITIVE, Binding.KEY_RIGHT);
        bind(controller, ExternalControllerBinding.AXIS_RZ_NEGATIVE, Binding.KEY_DOWN);
        bind(controller, ExternalControllerBinding.AXIS_RZ_POSITIVE, Binding.KEY_UP);

        bind(controller, KeyEvent.KEYCODE_BUTTON_A, Binding.MOUSE_LEFT_BUTTON);
        bind(controller, KeyEvent.KEYCODE_BUTTON_X, Binding.MOUSE_RIGHT_BUTTON);
        bind(controller, KeyEvent.KEYCODE_BUTTON_B, Binding.KEY_ESC);
        bind(controller, KeyEvent.KEYCODE_BUTTON_Y, Binding.KEY_Q);         // select the army
        bind(controller, KeyEvent.KEYCODE_BUTTON_START, Binding.KEY_ESC);
        bind(controller, KeyEvent.KEYCODE_BUTTON_THUMBL, Binding.KEY_B);    // select a builder

        // Hold L1 (Ctrl) with the D-pad to make army group 1 to 4, and use the D-pad alone to select it
        bind(controller, KeyEvent.KEYCODE_BUTTON_L1, Binding.KEY_CTRL_L);
        bind(controller, KeyEvent.KEYCODE_BUTTON_R1, Binding.KEY_SHIFT_L);
        bind(controller, KeyEvent.KEYCODE_DPAD_UP, Binding.KEY_1);
        bind(controller, KeyEvent.KEYCODE_DPAD_RIGHT, Binding.KEY_2);
        bind(controller, KeyEvent.KEYCODE_DPAD_DOWN, Binding.KEY_3);
        bind(controller, KeyEvent.KEYCODE_DPAD_LEFT, Binding.KEY_4);

        // Triggers: zoom out and in while held
        bind(controller, KeyEvent.KEYCODE_BUTTON_L2, Binding.KEY_KP_2);
        bind(controller, KeyEvent.KEYCODE_BUTTON_R2, Binding.KEY_KP_8);
    }

    private static void bind(ExternalController controller, int input, Binding output) {
        ExternalControllerBinding binding = new ExternalControllerBinding();
        binding.setKeyCode(input);
        binding.setBinding(output);
        controller.addControllerBinding(binding);
    }
}
