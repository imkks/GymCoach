# GymCoach release R8 rules.
# Dependencies (Room, Compose, CameraX, OkHttp, coroutines) ship consumer
# rules; the keeps below cover JNI/reflection surfaces those rules do not
# fully cover. Keep this conservative: obfuscating app code is desirable,
# breaking native pose inference or the database is not.

# Readable (deobfuscatable) stack traces for crash reports; class/method
# names are still obfuscated in the shipped artifact, mapping.txt decodes.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
# Generic signatures / annotations are read reflectively by Room, Compose
# runtime and coroutines.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Keep GymCoach BuildConfig (read reflectively by tooling; also documents
# that DEEPSEEK_API_KEY is empty in release — see build.gradle.kts).
-keep class com.evertrail.gymcoach.BuildConfig { *; }

# --- Room ---------------------------------------------------------------
# Room generates *_Impl classes instantiated reflectively by
# Room.databaseBuilder (it looks up "<Database>_Impl" by name), so the
# generated implementations and their constructors must survive shrinking
# and renaming. Entities/DAOs are referenced directly by generated code
# and need no keep; export/import (data/transfer) uses manual org.json
# with literal string keys, so no field-name reflection is involved.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class **_Impl { <init>(); }
-dontwarn androidx.room.paging.**

# --- DataStore Preferences ---------------------------------------------
# Backed by protobuf-lite; generated message classes are accessed via
# reflection/descriptor machinery.
-keep class androidx.datastore.** { *; }
-dontwarn androidx.datastore.**

# --- Kotlin / coroutines -------------------------------------------------
# Coroutine state machines and ContinuationImpl are reached reflectively
# for stack-trace recovery; kotlinx-coroutines ships consumer rules, this
# is belt-and-braces for the Android dispatcher service loader.
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**

# --- MediaPipe Tasks Vision (JNI & protobuf reflection) ------------------
-keep class com.google.mediapipe.** { *; }
-keep interface com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
-dontwarn com.google.auto.value.**
-dontwarn autovalue.shaded.**
-dontwarn javax.lang.model.**

# --- ONNX Runtime Mobile (JNI) -------------------------------------------
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# --- CameraX --------------------------------------------------------------
# CameraX ships consumer rules; keep is retained because camera2 interop
# reflects over vendor extension classes on some OEM builds.
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**

# --- JNI generally ---------------------------------------------------------
# Any native method's declaring class/method name is part of the JNI
# contract and must not be renamed.
-keepclasseswithmembernames class * {
    native <methods>;
}

# --- OkHttp / Okio optional platform annotations ---------------------------
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn java.lang.instrument.**
