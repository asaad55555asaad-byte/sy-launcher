# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class com.sylauncher.tv.**$$serializer { *; }
-keepclassmembers class com.sylauncher.tv.** {
    *** Companion;
}
-keepclasseswithmembers class com.sylauncher.tv.** {
    kotlinx.serialization.KSerializer serializer(...);
}
