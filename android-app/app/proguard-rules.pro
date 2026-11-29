# DeepAI Code Remote - release rules.
#
# Minification is disabled in app/build.gradle.kts for now. When it is
# enabled, keep the serialized DTOs and their generated serializers.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

-keepclassmembers class com.deepai.remote.data.PairingPayload {
    *** Companion;
}
-keepclasseswithmembers class com.deepai.remote.data.PairingPayload {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.deepai.remote.data.PairingPayload$$serializer { *; }