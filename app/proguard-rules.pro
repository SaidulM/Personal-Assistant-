# Keep model classes used by Gson/Retrofit.
-keep class com.personalassistant.data.api.** { *; }
-keep class com.google.gson.** { *; }

# Strip Log calls in release builds so nothing sensitive can ever be printed.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}

# Room
-keep class androidx.room.** { *; }
