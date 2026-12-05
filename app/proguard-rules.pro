-keep class com.vladislav.carlauncher.** { *; }
-keepclassmembers class ** {
    @androidx.compose.runtime.Composable <methods>;
}
