# Room entities and DAOs are kept by the Room artifacts' consumer rules.
# Broadcast receivers are referenced from the manifest and kept automatically.

# Media3 fits videos and sounds into jars. When R8 merges its classes with others, a cast to LogSessionId
# (Android 12+) turns up on a path every phone takes, and older ones crash. Unused code may still go.
-keep,allowshrinking,allowobfuscation class androidx.media3.** { *; }
