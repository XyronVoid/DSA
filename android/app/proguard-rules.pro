# The page calls these methods by name, so they must keep their names.
-keepclassmembers class com.priyanshu.teer.MainActivity$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}
