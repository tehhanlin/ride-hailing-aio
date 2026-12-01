# Keep kotlinx.serialization generated serializers for API response models.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class sg.tehhanlin.ridecompare.**$$serializer { *; }
-keepclassmembers class sg.tehhanlin.ridecompare.** {
    *** Companion;
}
-keepclasseswithmembers class sg.tehhanlin.ridecompare.** {
    kotlinx.serialization.KSerializer serializer(...);
}
