# CyberBreach / Hack Solver 2077 ProGuard / R8 rules
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Modelos puros do solver e OCR
-keep class br.com.flavio.cyberbreach.model.** { *; }

# ML Kit / Firebase ComponentDiscovery (instanciados por reflexao no MlKitInitProvider)
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
}
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text_bundled_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_common.** { *; }

# Evita warnings opcionais do ML Kit / CameraX
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
-dontwarn androidx.camera.**
