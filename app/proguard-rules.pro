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

# Keep classes and members marked @UsedInJNI
-keep,allowobfuscation @interface org.eu.nl.syu.yareader.engine.UsedInJNI

-keep @org.eu.nl.syu.yareader.engine.UsedInJNI class * {*;}

-keepclasseswithmembers class * {
    @org.eu.nl.syu.yareader.engine.UsedInJNI <methods>;
}

-keepclasseswithmembers class * {
    @org.eu.nl.syu.yareader.engine.UsedInJNI <fields>;
}

-keepclasseswithmembers class * {
    @org.eu.nl.syu.yareader.engine.UsedInJNI <init>(...);
}

# below are the classes and fields used on the JNI side.
-keep public class org.eu.nl.syu.yareader.engine.CREngineNGBinding {
    native <methods>;
}

-keep public class org.eu.nl.syu.yareader.engine.LVDocViewWrapper {
    native <methods>;
    private org.eu.nl.syu.yareader.engine.DocViewCallback jni_docviewCallback;
}

-keepclassmembers class * implements org.eu.nl.syu.yareader.engine.DocViewCallback {
    void onLoadFileStart(java.lang.String);
    java.lang.String onLoadFileFormatDetected(org.eu.nl.syu.yareader.models.DocumentFormat);
    void onLoadFileEnd();
    void onLoadFileFirstPagesReady();
    boolean onLoadFileProgress(int);
    void onFormatStart();
    void onFormatEnd();
    boolean onFormatProgress(int);
    boolean onExportProgress(int);
    void onLoadFileError(java.lang.String);
    void onExternalLink(java.lang.String, java.lang.String);
    void onImageCacheClear();
    boolean onRequestReload();
}

# For some reasons @UsedInJNI not work here...
-keepclassmembers public class org.eu.nl.syu.yareader.engine.CREngineNGBinding$FontFamily {
    int code;
}
