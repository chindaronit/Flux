# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Suppress Guava J2ObjC annotation missing classes
-dontwarn com.google.j2objc.annotations.**

# Keep kotlinx.serialization generated serializers
-keepclassmembers class **$$serializer { *; }

# Keep Serializable classes
-keep @kotlinx.serialization.Serializable class * { *; }

# Keep sealed subclasses of RecurrenceRule
-keep class com.flux.data.model.RecurrenceRule** { *; }

# Keep enum constants
-keepclassmembers enum * {
    *;
}

# Keep polymorphic serialization metadata
-keepattributes *Annotation*

# Keep Kotlin metadata (critical)
-keep class kotlin.Metadata { *; }

# iCal4j 4.4 falls back to the platform zone database when provider registration is unavailable.
-dontwarn java.time.zone.ZoneRulesProvider
# Optional annotation on ThreeTen-Extra's Interval.toString().
-dontwarn org.joda.convert.ToString
