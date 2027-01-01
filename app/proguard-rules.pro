# Keep JNI native bridge methods intact
-keep class com.rustplay.video.RustCore {
    native <methods>;
    public static <methods>;
}
