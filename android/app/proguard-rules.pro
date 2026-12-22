# Keep GymCoach BuildConfig & JNI-facing model classes
-keep class com.evertrail.gymcoach.BuildConfig { *; }

# MediaPipe Tasks Vision (JNI & protobuf reflection)
-keep class com.google.mediapipe.** { *; }
-keep interface com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
-dontwarn com.google.auto.value.**
-dontwarn autovalue.shaded.**
-dontwarn javax.lang.model.**

# ONNX Runtime Mobile (JNI)
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# CameraX
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**

# OkHttp / Okio optional platform annotations
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn java.lang.instrument.**

# Room SQLite
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Security Crypto / Tink
-dontwarn androidx.security.crypto.**
-dontwarn com.google.errorprone.annotations.**
