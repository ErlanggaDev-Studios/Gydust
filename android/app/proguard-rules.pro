-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

-keepclassmembers class id.gydust.app.data.** {
    *** Companion;
}
-keepclasseswithmembers class id.gydust.app.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
