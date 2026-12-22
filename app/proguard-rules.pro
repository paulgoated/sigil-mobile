# Keep @Serializable models and their generated serializers.
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class io.github.rafaelvons.riff.**$$serializer { *; }
-keepclassmembers class io.github.rafaelvons.riff.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.rafaelvons.riff.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Rust finds these by name.
-keep class io.github.rafaelvons.riff.data.Core { native <methods>; }
-keep interface io.github.rafaelvons.riff.data.Core$Host { *; }
-keepclassmembers class * implements io.github.rafaelvons.riff.data.Core$Host { *; }

-dontwarn org.slf4j.**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ── NewPipe Extractor (rules from the NewPipe app) ──
-dontobfuscate
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }
-keep class org.mozilla.javascript.* { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.javascript.engine.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.JavaToJSONConverters
-dontwarn org.mozilla.javascript.tools.**
-keep class javax.script.** { *; }
-dontwarn javax.script.**
-keep class jdk.dynalink.** { *; }
-dontwarn jdk.dynalink.**
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
}
-keep class org.ocpsoft.prettytime.i18n.Resources* { *; }
-dontwarn java.beans.**
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**
