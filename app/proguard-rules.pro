# قواعد ProGuard — دفتري
# التطبيق مش بيعمل minify حاليًا، بس الملف موجود عشان البناء ما يشتكيش.

-keep class com.daftari.app.** { *; }
# PDFBox-Android: الموارد (glyphlist وغيرها) وكل الكلاسات تفضل محفوظة
-keep class com.tom_roush.** { *; }
-keep class com.tom_roush.pdfbox.android.** { *; }
-dontwarn com.tom_roush.**
-dontwarn org.json.**
