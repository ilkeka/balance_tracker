# Project-specific R8 rules for the release build.

# kotlinx.serialization: keep generated serializers and their Companion objects.
# Navigation routes and sync payloads are serialized through generated serializers.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

-keep,includedescriptorclasses class **$$serializer { *; }
-keepclassmembers class ** {
    *** Companion;
}
-keepclasseswithmembers class ** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Koin resolves types and qualifiers at runtime from class references.
-keep class org.koin.** { *; }
-keepclassmembers class org.koin.** { *; }

# Play Console's "Edge-to-edge may not display for all users" warning is a
# static check for an enableEdgeToEdge()/EdgeToEdge.enable() call site in the
# release DEX. R8 inlines this call away by default, even though MainActivity
# calls enableEdgeToEdge(). Keep the whole class (including the synthetic
# default-argument bridge that Kotlin generates) so the call site survives.
-keep class androidx.activity.EdgeToEdge { *; }
