/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

#ifndef LVDOCVIEW_WRAPPER_H
#define LVDOCVIEW_WRAPPER_H

#include <jni.h>

#ifdef __cplusplus
extern "C" {
#endif

JNIEXPORT jlong JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_newLVDocView_1native
        (JNIEnv *, jobject);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    deleteLVDocView_native
 * Signature: (J)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_deleteLVDocView_1native
        (JNIEnv *, jobject, jlong);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    loadDocument_native
 * Signature: (JLjava/lang/String;[BILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Z)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_loadDocument_1native
        (JNIEnv *, jobject, jlong, jstring, jbyteArray, jint, jstring, jstring, jstring, jboolean);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    loadForPage_native
 * Signature: (JLjava/lang/String;[BILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)I
 */
JNIEXPORT jint JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_loadForPage_1native
        (JNIEnv *, jobject, jlong, jstring, jbyteArray, jint, jstring, jstring, jstring, jstring);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getLoadedFile_native
 * Signature: (JLorg/eu/nl/syu/yareader/engine/LoadedFile;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getLoadedFile_1native
        (JNIEnv *, jobject, jlong, jobject);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    renderPage_native
 * Signature: (JLorg/eu/nl/syu/yareader/engine/PixelTarget;)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_renderPage_1native
        (JNIEnv *, jobject, jlong, jobject);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    renderPageAhead_native
 * Signature: (JLorg/eu/nl/syu/yareader/engine/PixelTarget;Ljava/lang/String;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_renderPageAhead_1native
        (JNIEnv *, jobject, jlong, jobject, jstring);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    layOut_native
 * Signature: (J)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_layOut_1native
        (JNIEnv *, jobject, jlong);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    stopLayout_native
 * Signature: (J)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_stopLayout_1native
        (JNIEnv *, jobject, jlong);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    resize_native
 * Signature: (JII)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_resize_1native
        (JNIEnv *, jobject, jlong, jint, jint);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    processCommand_native
 * Signature: (JII)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_processCommand_1native
        (JNIEnv *, jobject, jlong, jint, jint);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getCurrentPageBookmark_native
 * Signature: (J)Lorg.eu.nl.syu.yareader/Bookmark;
 */
JNIEXPORT jobject JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getCurrentPageBookmark_1native
        (JNIEnv *, jobject, jlong);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getPageText_native
 * Signature: (JI)Ljava/lang/String;
 */
JNIEXPORT jstring JNICALL Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getPageText_1native
        (JNIEnv *, jobject, jlong, jint);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getPositionProps_native
 * Signature: (Ljava/lang/String;Z)Lorg.eu.nl.syu.yareader/PositionProperties;
 */
JNIEXPORT jobject JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getPositionProps_1native
        (JNIEnv *, jobject, jlong, jstring, jboolean);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getAvgTextLineHeight_native
 * Signature: (J)I
 */
JNIEXPORT jint JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getAvgTextLineHeight_1native
        (JNIEnv *, jobject, jlong);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    checkLink_native
 * Signature: (JIII)Ljava/lang/String;
 */
JNIEXPORT jstring JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_checkLink_1native
        (JNIEnv *, jobject, jlong, jint, jint, jint);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    checkBookmark_native
 * Signature: (JIILorg.eu.nl.syu.yareader/Bookmark;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_checkBookmark_1native
        (JNIEnv *, jobject, jlong, jint, jint, jobject);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getEmbeddedImage_native
 * Signature: (JIILorg/eu/nl/syu/yareader/engine/PixelAllocator;)Lorg/eu/nl/syu/yareader/engine/PixelTarget;
 */
JNIEXPORT jobject JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getEmbeddedImage_1native
        (JNIEnv *, jobject, jlong, jint, jint, jobject);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    goLink_native
 * Signature: (JLjava/lang/String;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_goLink_1native
        (JNIEnv *, jobject, jlong, jstring);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    goToPosition_native
 * Signature: (JLjava/lang/String;Z)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_goToPosition_1native
        (JNIEnv *, jobject, jlong, jstring, jboolean);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getSettings_native
 * Signature: (JLjava/util/Properties;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getSettings_1native
        (JNIEnv *, jobject, jlong, jobject);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    applySettings_native
 * Signature: (JLjava/util/Properties;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_applySettings_1native
        (JNIEnv *, jobject, jlong, jobject);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setBatteryState_native
 * Signature: (JIII)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setBatteryState_1native
        (JNIEnv *, jobject, jlong, jint, jint, jint);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    isTimeChanged_native
 * Signature: (J)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_isTimeChanged_1native
        (JNIEnv *, jobject, jlong);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    updateCache_native
 * Signature: (JJ)I
 */
JNIEXPORT jint JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_updateCache_1native
        (JNIEnv *, jobject, jlong, jlong);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    cancelLongCachingOperation_native
 * Signature: (J)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_cancelLongCachingOperation_1native
        (JNIEnv *, jobject, jlong);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    updateBookInfo_native
 * Signature: (JLorg.eu.nl.syu.yareader/BookInfo;Z)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_updateBookInfo_1native
        (JNIEnv *, jobject, jlong, jobject);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    createDefaultDocument_native
 * Signature: (JLjava/lang/String;Ljava/lang/String;)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_createDefaultDocument_1native
        (JNIEnv *, jobject, jlong, jstring, jstring);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setPageBackgroundTexture_native
 * Signature: (J[BZ)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setPageBackgroundTexture_1native
        (JNIEnv *, jobject, jlong, jbyteArray, jboolean);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getTOC_native
 * Signature: (J)Lorg.eu.nl.syu.yareader/DocumentTOCItem;
 */
JNIEXPORT jobject JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getTOC_1native
        (JNIEnv *, jobject, jlong);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    canGoBack_native
 * Signature: (J)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_canGoBack_1native
        (JNIEnv *, jobject, jlong);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getBookCoverData_native
 * Signature: (J)[B
 */
JNIEXPORT jbyteArray JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getBookCoverData_1native(
        JNIEnv *, jobject, jlong);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getSelection_native
 * Signature: (JLorg.eu.nl.syu.yareader/Selection;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getSelection_1native
        (JNIEnv *, jobject, jlong, jobject);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    selectText_native
 * Signature: (JIIIIZ)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_selectText_1native
        (JNIEnv *, jobject, jlong, jint, jint, jint, jint, jboolean);

/*
 * Method:    extendSelection_native
 * Signature: (JLjava/lang/String;Ljava/lang/String;IIZ)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_extendSelection_1native
        (JNIEnv *, jobject, jlong, jstring, jstring, jint, jint, jboolean);

/*
 * Method:    getSelectionPlaces_native
 * Signature: (J)[I
 */
JNIEXPORT jintArray JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getSelectionPlaces_1native
        (JNIEnv *, jobject, jlong);

/*
 * Method:    getSelectionText_native
 * Signature: (JI)Ljava/lang/String;
 */
JNIEXPORT jstring JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getSelectionText_1native
        (JNIEnv *, jobject, jlong, jint);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    clearSelection_native
 * Signature: (J)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_clearSelection_1native
        (JNIEnv *, jobject, jlong);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    docToWindowPoint_native
 * Signature: (JLorg/eu/nl/syu/yareader/engine/PagePoint;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_docToWindowPoint_1native
        (JNIEnv *, jobject, jlong, jobject);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setBookmarks_native
 * Signature: (J[Lorg.eu.nl.syu.yareader/Bookmark;)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setBookmarks_1native
        (JNIEnv *, jobject, jlong, jobjectArray);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setForceScrollViewMode_native
 * Signature: (JZ)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setForceScrollViewMode_1native
        (JNIEnv *, jobject, jlong, jboolean);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setDecimalPointChar_native
 * Signature: (JC)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setDecimalPointChar_1native
        (JNIEnv *, jobject, jlong, jchar);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    applyPageInsets_native
 * Signature: (JIIIIZ)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_applyPageInsets_1native
        (JNIEnv *env, jobject, jlong, jint, jint, jint, jint, jboolean);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setScreenShape_native
 * Signature: (J[I[I)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setScreenShape_1native
        (JNIEnv *, jobject, jlong, jintArray, jintArray);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setShownDetails_native
 * Signature: (JLjava/lang/String;Ljava/lang/String;)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setShownDetails_1native
        (JNIEnv *, jobject, jlong, jstring, jstring);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setStatusAccentColor_native
 * Signature: (JI)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setStatusAccentColor_1native
        (JNIEnv *, jobject, jlong, jint);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    findTextAll_native
 * Signature: (JLjava/lang/String;ZI)[Lorg.eu.nl.syu.yareader/SearchResultItem;
 */
JNIEXPORT jobjectArray JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_findTextAll_1native
        (JNIEnv *, jobject, jlong, jstring, jboolean, jint);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    selectSearchResult_native
 * Signature: (JLorg.eu.nl.syu.yareader/SearchResultItem;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_selectSearchResult_1native
        (JNIEnv *, jobject, jlong, jobject);

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getDocumentImages_native
 * Signature: (J)[Lorg.eu.nl.syu.yareader/DocumentImage;
 */
JNIEXPORT jobjectArray JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getDocumentImages_1native
        (JNIEnv *, jobject, jlong);

#ifdef __cplusplus
}
#endif

#endif  // LVDOCVIEW_WRAPPER_H
