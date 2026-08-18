# Components named in AndroidManifest.xml are kept by R8 automatically. They are
# pinned anyway because they are the entire app.
-keep class com.example.gyroscop.MainActivity { *; }
-keep class com.example.gyroscop.GyroService { *; }

# Sensor callbacks are invoked by the framework.
-keepclassmembers class * implements android.hardware.SensorEventListener {
    public void onSensorChanged(android.hardware.SensorEvent);
    public void onAccuracyChanged(android.hardware.Sensor, int);
}

# Views inflated from XML are constructed reflectively.
-keepclassmembers class * extends android.view.View {
    public <init>(android.content.Context, android.util.AttributeSet);
}

# onClick="..." handlers referenced from layouts.
-keepclassmembers class * extends android.app.Activity {
    public void *(android.view.View);
}
