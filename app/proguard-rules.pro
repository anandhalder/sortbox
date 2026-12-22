# R8 rules for release builds. Libraries (Room, Compose, WorkManager, kotlinx-serialization)
# ship their own consumer rules; these cover our code.

# Backups are kotlinx-serialization classes in :core; keep their generated serializers.
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keep,includedescriptorclasses class app.sortbox.core.**$$serializer { *; }
-keepclassmembers class app.sortbox.core.** {
    *** Companion;
}
-keepclasseswithmembers class app.sortbox.core.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Components the system starts by name from the manifest are kept by AAPT; widget and
# receivers included. Keep line numbers so Play Console crash stacks are readable.
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
