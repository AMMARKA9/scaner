# OpenCV native bridge & JNI classes
-keep class org.opencv.** { *; }
-dontwarn org.opencv.**

# Tesseract4Android JNI classes
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
-dontwarn com.googlecode.tesseract.android.**

# PDFBox-Android reflection & font/encryption classes
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class org.spongycastle.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.tom_roush.fontbox.**
-dontwarn org.spongycastle.**
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# Room entities
-keep class com.example.data.** { *; }
-keep class com.example.model.** { *; }

# Keep source line numbers for debugging
-keepattributes SourceFile,LineNumberTable
