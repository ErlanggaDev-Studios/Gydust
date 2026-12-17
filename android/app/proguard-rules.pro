-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

-keepclassmembers class id.libratamentum.app.data.** {
    *** Companion;
}
-keepclasseswithmembers class id.libratamentum.app.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
