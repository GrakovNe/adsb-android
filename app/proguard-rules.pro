# Keep kotlinx.serialization generated adapters.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class org.grakovne.adsb.** {
  *** Companion;
}
-keepclasseswithmembers class org.grakovne.adsb.** {
  kotlinx.serialization.KSerializer serializer(...);
}
