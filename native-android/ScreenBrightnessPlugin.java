package com.quangcat.ledalarmclock;

import android.view.Window;
import android.view.WindowManager;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "ScreenBrightness")
public class ScreenBrightnessPlugin extends Plugin {
  @PluginMethod
  public void setBrightness(PluginCall call) {
    Double value = call.getDouble("brightness");
    if (value == null) {
      call.reject("Missing brightness");
      return;
    }
    final float clamped = (float) Math.max(0.01f, Math.min(1.0f, value));
    getActivity().runOnUiThread(() -> {
      Window window = getActivity().getWindow();
      if (window != null) {
        WindowManager.LayoutParams attrs = window.getAttributes();
        attrs.screenBrightness = clamped;
        window.setAttributes(attrs);
      }
      JSObject ret = new JSObject();
      ret.put("brightness", clamped);
      call.resolve(ret);
    });
  }
}
