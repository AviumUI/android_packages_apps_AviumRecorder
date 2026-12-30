# Keep entry-point Activity, Foreground Service, FileProvider, and ViewModel
-keep class org.avium.recorder.RecorderActivity { *; }
-keep class org.avium.recorder.engine.RecordingService { *; }
-keep class org.avium.recorder.ui.RecorderViewModel { *; }
-keep class androidx.core.content.FileProvider { *; }

# Keep Kotlin coroutines ServiceLoader & Compose runtime classes used reflectively
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keep class * implements kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keep class * implements kotlinx.coroutines.CoroutineExceptionHandler { *; }

# Keep ViewModel constructors instantiated reflectively by ViewModelProvider
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    public <init>();
}
