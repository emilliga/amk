# Android manifest entrypoints and ML Kit consumer rules are retained by AGP.
# Keep source line information for owner-held release mapping files.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# The core-only build accesses optional ML Kit bridges through reflection.
-keep class com.emili.adaptivekeyboard.DictionaryTextMlKit { public static *; }
-keep class com.emili.adaptivekeyboard.LocalTranslationMlKit { public static *; }
