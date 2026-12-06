# Libraries (Coil, Media3, Compose, Biometric) ship their own keep rules.
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.checkerframework.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn okhttp3.internal.platform.**

-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
