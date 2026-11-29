# Keep youtubedl-android Jackson mappers & native bridges intact
-keep class com.yausername.** { *; }
-dontwarn com.yausername.**
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**

# Keep kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.elfred434.loadtify.**$$serializer { *; }
-keepclassmembers class com.elfred434.loadtify.** {
    *** Companion;
}
-keepclasseswithmembers class com.elfred434.loadtify.** {
    kotlinx.serialization.KSerializer serializer(...);
}
