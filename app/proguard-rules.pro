# Keep kotlinx.serialization generated adapters.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class org.grakovne.adsb.** {
  *** Companion;
}
-keepclasseswithmembers class org.grakovne.adsb.** {
  kotlinx.serialization.KSerializer serializer(...);
}

# MapLibre's native layer resolves its Java callbacks (sprite/style listeners,
# gesture handlers) by name over JNI; R8 renaming or removing them aborts the
# process inside libmaplibre.so. Keep the SDK surface unobfuscated.
-keep class org.maplibre.android.** { *; }
-dontwarn org.maplibre.android.**
