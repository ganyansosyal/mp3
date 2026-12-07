## NewPipeExtractor
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-keep class org.schabi.newpipe.extractor.** { *; }

-dontwarn com.google.re2j.**

## OkHttp / Okio
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

## Media3 ve Compose kendi kurallarını kütüphane içinde getirir.
## Tüm paketi tutmak küçültmeyi boşa çıkarır; yalnızca manifestteki servis sabitlenir.
-keep class com.ganyansosyal.mp3.PlaybackService { <init>(); }

## Çökme raporlarında satır numarası
-keepattributes SourceFile,LineNumberTable
