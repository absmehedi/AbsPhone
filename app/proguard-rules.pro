# Linphone SDK: Java classes are called from native code (JNI) by name, keep them all.
-keep class org.linphone.** { *; }
-keep interface org.linphone.** { *; }
-dontwarn org.linphone.**
-keepclasseswithmembernames class * { native <methods>; }

# Keep line numbers for readable crash reports.
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
