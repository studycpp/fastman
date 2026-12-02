# Room / DataStore / Coil ship their own consumer rules.
# Keep JSON model field names out of obfuscation is unnecessary because parsing is manual.
-keepattributes *Annotation*
-dontwarn org.jetbrains.annotations.**
