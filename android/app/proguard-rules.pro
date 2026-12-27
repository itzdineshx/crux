# Proguard / R8 rules for Crux / OpenField

# LiteRT-LM Local AI Engine native JNI methods and model loaders
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
-keepclasseswithmembernames class * {
    native <methods>;
}

# Room Database Entities, DAOs, and TypeConverters
-keep class androidx.room.** { *; }
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keepclassmembers class * {
    @androidx.room.TypeConverter *;
}
-keep class com.openfield.app.data.local.entity.** { *; }
-keep class com.openfield.app.data.local.dao.** { *; }

# Domain models & JSON serialization (CitationValidator, KnowledgeModels, etc.)
-keep class com.openfield.app.core.model.** { *; }
-keep class com.openfield.app.feature.document.rag.** { *; }
-keep class org.json.** { *; }

# PDFBox Android
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**

# Tesseract4Android & Leptonica (FOSS OCR)
-keep class com.googlecode.tesseract.** { *; }
-keep class com.googlecode.leptonica.** { *; }
-dontwarn com.googlecode.tesseract.**
-dontwarn com.googlecode.leptonica.**

# Kotlin Coroutines and Reflection metadata
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Jetpack Compose
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**

# Android Speech Recognition — framework classes are never stripped, but keep app-layer
# voice engine classes in release builds so R8 does not inline away the RecognitionListener
-keep class android.speech.** { *; }
-keep class com.openfield.app.feature.voice.** { *; }
