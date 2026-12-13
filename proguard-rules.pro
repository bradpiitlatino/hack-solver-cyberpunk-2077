# CyberBreach ProGuard / R8 rules
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Modelos puros do solver e OCR
-keep class br.com.flavio.cyberbreach.model.** { *; }

# Evita warnings opcionais do ML Kit / CameraX
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
-dontwarn androidx.camera.**
