-keep class kotlinx.serialization.** { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.personal.fitlog.** {
    *** Companion;
}
-keepclasseswithmembers class com.personal.fitlog.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn org.slf4j.**
-dontwarn okhttp3.**
-dontwarn okio.**
