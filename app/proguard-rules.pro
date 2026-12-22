-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
# PDFBox: картинки JPEG2000 не обязательны, а классы защиты он ищет по имени.
-dontwarn com.gemalto.jp2.**
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
# Распознаватель вызывает эти классы из машинного кода.
-keep class com.googlecode.** { *; }
