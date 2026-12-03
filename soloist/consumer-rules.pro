# Soloist's JSON records (kotlinx.serialization) are read by generated serializers, not reflection.
-keepclassmembers class dev.lelonio.square.playback.soloist.** {
    *** Companion;
}
-keepclasseswithmembers class dev.lelonio.square.playback.soloist.** {
    kotlinx.serialization.KSerializer serializer(...);
}
