# CifraClave Android ProGuard / R8 Rules
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class com.cifraclave.android.data.** { *; }
-keep class kotlinx.serialization.** { *; }
