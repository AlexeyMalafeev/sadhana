# kotlinx-serialization ships its own rules; keep our @Serializable models' companions just in case.
-keepclassmembers class sadhana.** {
    *** Companion;
}
-keepclasseswithmembers class sadhana.** {
    kotlinx.serialization.KSerializer serializer(...);
}
