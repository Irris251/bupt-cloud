# CameraX Camera2 provider instantiated via reflection
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
-keep class * implements androidx.camera.core.CameraXConfig$Provider { *; }
-keepclassmembers class androidx.camera.** { *; }

# Keep AndroidManifest components
-keep class cn.edu.bupt.cloud.MainActivity { *; }
-keep class cn.edu.bupt.cloud.BuptCloudApplication { *; }
-keep class cn.edu.bupt.cloud.core.ReminderReceiver { *; }
