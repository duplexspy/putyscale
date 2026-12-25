# Keep JNI native bridge
-keepclasseswithmembernames class com.putyscale.app.native.NativeEngine {
    native <methods>;
}
-keep class com.putyscale.app.native.** { *; }

# Keep Room entities
-keep class com.putyscale.app.data.local.** { *; }

# Keep OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
