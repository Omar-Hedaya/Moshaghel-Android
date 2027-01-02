# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.kts.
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

-dontwarn org.xmlpull.v1.**
-dontnote org.xmlpull.v1.**

# R8 9.5.29 can rewrite these continuation parameters differently across identical builds.
-keepclassmembers,allowshrinking,allowobfuscation class kotlinx.coroutines.flow.FlowKt__LimitKt {
    private static java.lang.Object emitAbort$FlowKt__LimitKt(kotlinx.coroutines.flow.FlowCollector, java.lang.Object, java.lang.Object, kotlin.coroutines.Continuation);
    public static java.lang.Object access$emitAbort$FlowKt__LimitKt(kotlinx.coroutines.flow.FlowCollector, java.lang.Object, java.lang.Object, kotlin.coroutines.Continuation);
}

# SMBJ loads the SPNEGO authenticator factory through Class.forName().
-keep class com.hierynomus.smbj.auth.SpnegoAuthenticator$Factory { <init>(); }

# mbassador discovers SMBJ event handlers by their @Handler annotation.
-keepclassmembers class com.hierynomus.** {
    @net.engio.mbassy.listener.Handler <methods>;
}

# Bouncy Castle registers JCA implementations by class name. SFTP uses an
# app-specific provider name so Android's stripped platform BC is untouched.
-keep class org.bouncycastle.jcajce.provider.** { public <init>(...); }
-keep class org.bouncycastle.jce.provider.** { public <init>(...); }

# mbassador creates the default handler invocation through Class.getConstructor().
-keepclassmembers,allowobfuscation class net.engio.mbassy.dispatch.ReflectiveHandlerInvocation {
    public <init>(net.engio.mbassy.subscription.SubscriptionContext);
}

# Optional runtime dependencies of the network libraries (smbj, mbassador,
# okhttp/bouncycastle) that are not present on Android. Safe to ignore.
-dontwarn javax.el.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.conscrypt.**
-dontwarn org.ietf.jgss.**
-dontwarn org.openjsse.**
-dontwarn java.rmi.UnmarshalException

# Screen Capture / Recording foreground service and floating bubble overlay callbacks.
-keep class dev.anilbeesetti.nextplayer.feature.capture.CapturePermissionActivity { *; }
-keep class dev.anilbeesetti.nextplayer.feature.capture.ScreenCaptureService { *; }
-keep class dev.anilbeesetti.nextplayer.feature.capture.CaptureBubbleService { *; }
-keep class * extends android.media.projection.MediaProjection$Callback { *; }

# Centralized storage manager models and SAF/MediaStore helpers.
-keep class dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager { *; }
-keep class dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelSaveResult { *; }
-keep enum dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder { *; }

# youtubedl-android (yt-dlp) & transitive archive / JSON / reflection dependencies
-keep class com.yausername.** { *; }
-keep class io.github.junkfood02.** { *; }
-keep class org.apache.commons.compress.** { *; }
-keep class org.apache.commons.io.** { *; }
-keep class org.apache.commons.lang3.** { *; }
-keep class org.tukaani.** { *; }
-keep class com.github.luben.zstd.** { *; }
-keep class net.lingala.zip4j.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class com.google.gson.** { *; }
-keep class dev.anilbeesetti.nextplayer.feature.social.YtDlpHelper { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn net.lingala.zip4j.**
-dontwarn org.apache.commons.io.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.apache.commons.lang3.**
-dontwarn org.tukaani.**
-dontwarn com.github.luben.zstd.**
-dontwarn com.google.gson.**
-dontwarn java.nio.file.**
-dontwarn javax.naming.**
-dontwarn org.brotli.**

# ML Kit On-Device Translation (optional runtime model download)
-keep class com.google.mlkit.nl.translate.** { *; }
-keep class com.google.mlkit.common.** { *; }
-keep class com.google.android.gms.tasks.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# TinyASR WebView/WASM JavaScript bridge
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class dev.anilbeesetti.nextplayer.feature.player.moshaghel.TinyAsrWebViewRunner { *; }
-keep class dev.anilbeesetti.nextplayer.feature.player.moshaghel.TinyAsrWebViewRunner$** { *; }
