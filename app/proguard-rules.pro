-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations

# Keep Bindas Cam domain models, ViewModels, and camera-core classes
-keep class com.bindascam.domain.model.** { *; }
-keep class com.bindascam.camera.core.** { *; }
-keep class com.bindascam.ui.viewmodel.** { *; }

# Keep Hilt & Dagger generated components and ViewModel factories
-keep class dagger.hilt.** { *; }
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keep class * implements dagger.hilt.internal.GeneratedComponent { *; }
-keep class **_HiltModules* { *; }
-keep class **Hilt_** { *; }
-keep class **_Factory { *; }

# Keep CameraX providers & interop
-keep class androidx.camera.** { *; }
-keep interface androidx.camera.** { *; }

-dontwarn com.google.mlkit.**
-dontwarn org.tensorflow.**
-dontwarn androidx.camera.**
