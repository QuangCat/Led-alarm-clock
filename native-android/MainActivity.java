package com.quangcat.ledalarmclock;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
  @Override
  public void onCreate(Bundle savedInstanceState) {
    registerPlugin(AlarmSchedulerPlugin.class);
    registerPlugin(ScreenBrightnessPlugin.class);
    super.onCreate(savedInstanceState);
  }
}
