# Keep Kotlinx Serialization generated classes
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.skullcreak.darby.data.model.**$$serializer { *; }
-keepclassmembers class com.skullcreak.darby.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.skullcreak.darby.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
