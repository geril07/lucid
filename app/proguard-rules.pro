# Keep kotlinx.serialization models & companion serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.personal.alarm.domain.model.**$$serializer { *; }
-keepclassmembers class com.personal.alarm.domain.model.** {
    *** Companion;
}
-keep,includedescriptorclasses class com.personal.alarm.update.**$$serializer { *; }
-keepclassmembers class com.personal.alarm.update.** {
    *** Companion;
}
