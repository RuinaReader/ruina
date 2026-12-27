# Rules of the crengine-ng engine: below are the classes and fields used on the JNI side.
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
