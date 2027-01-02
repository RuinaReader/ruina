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

#include "lvdocview_wrapper.h"
#include "crengine-ng-jni.h"
#include "crjni-accessors.h"
#include "bookinput.h"
#include "crjnienv.h"
#include "jnigraphicslib.h"
#include "lvdocview_wrapper_private.h"
#include "lvdocviewcallback-jnibridge.h"
#include "lvdocviewcmd_extra.h"

#include <crbookformats.h>
#include <fb2def.h>
#include <ldomdocument.h>
#include <lvcolordrawbuf.h>
#include <lvgraydrawbuf.h>
#include <lvstreamutils.h>

#include <algorithm>
#include <ctime>
#include <string>
#include <vector>

#include <crimageinfo.h>
#include <lvstreamutils.h>

#ifdef __cplusplus
extern "C" {
#endif

static bool isPdfFileName(const lString32 &fileName) {
  lString32 lower = fileName;
  lower.lowercase();
  return lower.endsWith(cs32(".pdf"));
}

/// Pages of a web site and Markdown have their pictures and styles in files of their own
static bool readsFilesBesideIt(const lString32 &fileName) {
  lString32 lower = fileName;
  lower.lowercase();
  for (const char *extension : {".htm", ".html", ".xhtml", ".shtml", ".md", ".mkd", ".markdown"})
    if (lower.endsWith(extension))
      return true;
  return false;
}

#ifdef CR_HAS_POPPLER
// Saved position in a PDF document: the prefix and the page number, from 0
#define PDF_POSITION_PREFIX "pdf:"
#define PDF_POSITION_PREFIX_LEN 4

// The page header is drawn by LVDocView, which knows nothing about the PDF
static void setPdfHeaderTitle(LVDocView *doc, const lString32 &fileName) {
  CRPropRef props = doc->getDocProps();
  if (props.isNull())
    return;
  props->setString(DOC_PROP_TITLE, LVExtractFilenameWithoutExtension(fileName));
  props->setString(DOC_PROP_AUTHORS, lString32::empty_str);
}

static int getPdfPercent(const LVPdfViewWrapperPrivate *pdfView) {
  const int pageCount = pdfView->getPageCount();
  const int currentPage = pdfView->getCurrentPage();
  if (pageCount <= 1)
    return 0;
  int percent = (int)((lInt64)currentPage * 10000 / (pageCount - 1));
  if (percent < 0)
    percent = 0;
  if (percent > 10000)
    percent = 10000;
  return percent;
}

static void updatePdfBookInfo(JNIEnv *env_, jobject jinfo,
                              LVPdfViewWrapperPrivate *pdfView) {
  CRObjectAccessor bookinfo(env_, jinfo);

  const lString32 title =
      LVExtractFilenameWithoutExtension(pdfView->getFilePath());

  CRStringField(bookinfo, "title").set(title);
  CRObjectField(bookinfo, "authors", "Ljava/util/Set;").set(nullptr);
  CRStringField(bookinfo, "series").setObject(nullptr);
  CRObjectField(bookinfo, "seriesNumber", "Ljava/lang/Integer;").set(nullptr);
  CRStringField(bookinfo, "language").setObject(nullptr);
  CRObjectField(bookinfo, "keywords", "Ljava/util/Set;").set(nullptr);
  CRStringField(bookinfo, "description").setObject(nullptr);

  CRObjectField formatField(bookinfo, "format",
                            "L" MODELS_PACKAGE_SIG "/DocumentFormat;");
  jobject currentFormat = formatField.getObject();
  if (currentFormat != nullptr) {
    jclass formatClazz = env_->GetObjectClass(currentFormat);
    jmethodID byId = env_->GetStaticMethodID(
        formatClazz, "byId", "(I)L" MODELS_PACKAGE_SIG "/DocumentFormat;");
    jobject jformat =
        env_->CallStaticObjectMethod(formatClazz, byId, doc_format_pdf);
    formatField.set(jformat);
  }

  CRObjectAccessor fileinfo(
      env_, CRFieldAccessor(bookinfo, "fileInfo", "L" MODELS_PACKAGE_SIG "/FileInfo;")
                .getObject());
  CRStringField(fileinfo, "fingerprint").set(pdfView->getFileHash());
}
#endif // CR_HAS_POPPLER

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    newLVDocView_native
 * Signature: ()J
 */
JNIEXPORT jlong JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_newLVDocView_1native(
    JNIEnv *, jobject) {
  auto *wrapper = new LVDocViewWrapperPrivate;
  return (jlong)wrapper;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    deleteLVDocView_native
 * Signature: (J)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_deleteLVDocView_1native(
    JNIEnv *, jobject, jlong instance) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  delete wrapper;
  CRLog::debug("deleteLVDocView_native(): resources released");
}

/// What was loaded, in the order of EngineDocument.Loaded
enum LoadedDocument { LOADED_NOTHING, LOADED_PART, LOADED_WHOLE };

/// See openBookInput()
/// @param position null for the whole book, else where the page is that is needed first
static LoadedDocument loadBook(JNIEnv *env_, jobject _this, jlong instance,
                               jstring jpath, jbyteArray jbytes,
                               jint descriptor, jstring jfingerprint,
                               jstring jname, jstring jentry, bool metadataOnly, const lString32 *position) {
  CRJNIEnv env(env_);
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  const lString32 path = env.fromJavaString(jpath);
  const lString32 name = env.fromJavaString(jname);
  const lString32 entry = env.fromJavaString(jentry);
  LVStreamRef stream = openBookInput(env, jpath, jbytes, descriptor, jfingerprint);
  if (stream.isNull())
    CRLog::error("Can't read %s", LCSTR(name));

  if (isPdfFileName(name)) {
#ifdef CR_HAS_POPPLER
    CRLog::info("Loading PDF document %s", LCSTR(name));
    wrapper->closeBook();
    if (stream.isNull())
      return LOADED_NOTHING;
    auto *pdfView = new LVPdfViewWrapperPrivate();
    pdfView->resize(doc->GetWidth(), doc->GetHeight());
    // By its path a big file is read bit by bit
    bool res = LVExtractFilename(path) != name
                   ? pdfView->loadDocument(stream, name)
                   : pdfView->loadDocument(path);
    if (!res) {
      delete pdfView;
      CRLog::error("PDF document %s was not loaded", LCSTR(name));
      return LOADED_NOTHING;
    }
    wrapper->setPdfView(pdfView);
    setPdfHeaderTitle(doc, name);
    return LOADED_WHOLE;
#else
    CRLog::error("PDF support not available, cannot load %s", LCSTR(name));
    return LOADED_NOTHING;
#endif
  }

  wrapper->closePdf();
  LVDocViewCallbackJNIBridge callback(env_, wrapper->getDocView(), _this);
  CRLog::info("Loading document %s %s", LCSTR(name), LCSTR(entry));
  bool res;
  bool isPart = false;
  const lChar32 *entryInArchive = entry.empty() ? nullptr : entry.c_str();
  if (entry.empty() && readsFilesBesideIt(name) &&
      LVExtractFilename(path) == name)
    // By path the engine looks at the whole folder, which is slow if it's big
    res = doc->LoadDocument(path.c_str(), metadataOnly);
  else if (position != nullptr)
    res = doc->LoadDocumentPart(stream, name.c_str(), entryInArchive, *position,
                                isPart);
  else
    res = doc->LoadDocument(stream, name.c_str(), metadataOnly, entryInArchive);
  if (res) {
    CRLog::info("Document %s is loaded successfully", LCSTR(name));
#ifdef _DEBUG
    env.dumpPropsToDebugLog(doc->getDocProps());
#endif
    return isPart ? LOADED_PART : LOADED_WHOLE;
  }
  CRLog::info("Document %s was not loaded due to an error", LCSTR(name));
  if (nullptr == doc->getDocument()) {
    // doc->LoadDocument() can return false with doc->m_doc == NULL when:
    // 1. I/O error - failed to open file
    // 2. open archive without supported files
    CRLog::error("Document is NULL, inserting stub.");
    doc->createDefaultDocument(cs32("Error"),
                               cs32("Error while opening file \"") + name +
                                   "\"!");
  }
  return LOADED_NOTHING;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    loadDocument_native
 * Signature: (JLjava/lang/String;[BILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Z)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_loadDocument_1native(
    JNIEnv *env, jobject _this, jlong instance, jstring jpath,
    jbyteArray jbytes, jint descriptor, jstring jfingerprint, jstring jname,
    jstring jentry,
    jboolean metadataOnly) {
  return loadBook(env, _this, instance, jpath, jbytes, descriptor,
                  jfingerprint, jname, jentry,
                  metadataOnly != JNI_FALSE, nullptr) == LOADED_WHOLE
             ? JNI_TRUE
             : JNI_FALSE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    loadForPage_native
 * Signature: (JLjava/lang/String;[BILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)I
 */
JNIEXPORT jint JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_loadForPage_1native(
    JNIEnv *env, jobject _this, jlong instance, jstring jpath,
    jbyteArray jbytes, jint descriptor, jstring jfingerprint, jstring jname,
    jstring jentry,
    jstring jposition) {
  const lString32 position = CRJNIEnv(env).fromJavaString(jposition);
  return loadBook(env, _this, instance, jpath, jbytes, descriptor,
                  jfingerprint, jname, jentry,
                  false, &position);
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    renderPage_native
 * Signature: (JLorg/eu/nl/syu/yareader/engine/PixelTarget;)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_renderPage_1native(
    JNIEnv *env, jobject _this, jlong instance, jobject target) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docview = wrapper->getDocView();
  LVDocViewCallbackJNIBridge callback(env, docview, _this);
  PixelTargetLock lock(env, target);
  LVDrawBuf *drawbuf = lock.buf();
  if (drawbuf == nullptr)
    return;
  if (!wrapper->isPdfDocumentOpened()) {
    // Otherwise pixels of a picture are left out, or shown twice
    drawbuf->setSmoothScalingImages(true);
    docview->Draw(*drawbuf, false);
    return;
  }
#ifdef CR_HAS_POPPLER
  auto *pdfView = wrapper->getPdfView();
  bool invertColors = docview->propsGetCurrent()->getIntDef("app.night.mode", 0) != 0;
  pdfView->draw(*drawbuf, invertColors);
  if (docview->getViewMode() == DVM_PAGES) {
    lUInt32 phi = docview->getPageHeaderInfo();
    int pageHeaderPos = docview->getPageheaderPosition();
    if (pageHeaderPos != 0 && docview->getPageHeaderHeight() > 0) {
      lvRect headerRc;
      docview->getPageHeaderRectangle(0, headerRc);
      docview->drawPageHeader(drawbuf, headerRc, pdfView->getCurrentPage(), phi,
                              pdfView->getPageCount());
    }
  }
#endif
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    renderPageAhead_native
 * Signature: (JLorg/eu/nl/syu/yareader/engine/PixelTarget;Ljava/lang/String;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_renderPageAhead_1native(
    JNIEnv *env, jobject _this, jlong instance, jobject target, jstring jposition) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docview = wrapper->getDocView();
  // (A PDF is never laid out)
  if (wrapper->isPdfDocumentOpened() || docview->IsRendered() || !docview->isDocumentOpened())
    return JNI_FALSE;
  if (jposition != nullptr) {
    const ldomXPointer place = docview->getDocument()->createXPointer(CRJNIEnv(env).fromJavaString(jposition));
    if (place.isNull())
      return JNI_FALSE;
    docview->setPlaceAhead(place);
  }
  LVDocViewCallbackJNIBridge callback(env, docview, _this);
  PixelTargetLock lock(env, target);
  LVDrawBuf *drawbuf = lock.buf();
  if (drawbuf == nullptr)
    return JNI_FALSE;
  drawbuf->setSmoothScalingImages(true);
  return docview->DrawAhead(*drawbuf) ? JNI_TRUE : JNI_FALSE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    layOut_native
 * Signature: (J)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_layOut_1native(
    JNIEnv *env, jobject _this, jlong instance) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  if (wrapper->isPdfDocumentOpened())
    return JNI_TRUE;
  auto *docview = wrapper->getDocView();
  LVDocViewCallbackJNIBridge callback(env, docview, _this);
  return docview->checkRenderUnlessStopped() ? JNI_TRUE : JNI_FALSE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    stopLayout_native
 * Signature: (J)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_stopLayout_1native(JNIEnv *, jobject, jlong instance) {
  ((LVDocViewWrapperPrivate *)instance)->getDocView()->stopRender();
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    resize_native
 * Signature: (II)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_resize_1native(
    JNIEnv *_env, jobject _this, jlong instance, jint width, jint height) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  LVDocViewCallbackJNIBridge callback(_env, doc, _this);
  doc->Resize(width, height);
  
#ifdef CR_HAS_POPPLER
  if (wrapper->isPdfDocumentOpened()) {
    wrapper->getPdfView()->resize(width, height);
  }
#endif
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    processCommand_native
 * Signature: (II)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_processCommand_1native(
    JNIEnv *_env, jobject _this, jlong instance, jint command, jint param) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
#ifdef CR_HAS_POPPLER
  if (wrapper->isPdfDocumentOpened()) {
    if (command == DCMD_CLOSE_BOOK)
      return wrapper->closeBook() ? JNI_TRUE : JNI_FALSE;
    return wrapper->getPdfView()->processCommand(command, param) ? JNI_TRUE
                                                                 : JNI_FALSE;
  }
#endif
  LVDocViewCallbackJNIBridge callback(_env, wrapper->getDocView(), _this);
  // CRLog::trace("processCommand_native(%d, %d) -- passing to LVDocView", cmd,
  // param);
  return wrapper->processCommand(command, param) != 0 ? JNI_TRUE
                                                                : JNI_FALSE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getCurrentPageBookmark_native
 * Signature: (J)Lorg.eu.nl.syu.yareader/Bookmark;
 */
JNIEXPORT jobject JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getCurrentPageBookmark_1native(
    JNIEnv *_env, jobject _this, jlong instance) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
#ifdef CR_HAS_POPPLER
  if (wrapper->isPdfDocumentOpened()) {
    auto *pdfView = wrapper->getPdfView();
    jclass cls = _env->FindClass(READER_PACKAGE_SIG "/Bookmark");
    jmethodID mid = _env->GetMethodID(cls, "<init>", "()V");
    jobject obj = _env->NewObject(cls, mid);
    CRObjectAccessor acc(_env, obj);
    const int pageNo = pdfView->getCurrentPage();
    const int pageCount = pdfView->getPageCount();
    lString32 pageText = cs32("Page ") + lString32::itoa(pageNo + 1) +
                         cs32(" / ") + lString32::itoa(pageCount);
    CRStringField(acc, "startPos")
        .set(cs32(PDF_POSITION_PREFIX) + lString32::itoa(pageNo));
    CRStringField(acc, "endPos").set(lString32::empty_str);
    CRStringField(acc, "titleText").set(pageText);
    CRStringField(acc, "posText").set(pageText);
    CRStringField(acc, "commentText").set(lString32::empty_str);
    CRIntField(acc, "percent").set(getPdfPercent(pdfView));
    CRIntField(acc, "type").set(0);
    CRLongField(acc, "timeStamp").set((lInt64)time(nullptr) * 1000);
    return obj;
  }
#endif
  auto *doc = wrapper->getDocView();
  if (!doc->isDocumentOpened())
    return nullptr;
  LVDocViewCallbackJNIBridge callback(_env, doc, _this);

  CRLog::trace("getCurrentPageBookmark_native: calling getBookmark()");
  ldomXPointer ptr = doc->getBookmark();
  if (ptr.isNull())
    return nullptr;
  CRBookmark bm(ptr);
  lString32 comment;
  lString32 titleText;
  lString32 posText;
  bm.setType(bmkt_pos);
  if (doc->getBookmarkPosText(ptr, titleText, posText)) {
    bm.setTitleText(titleText);
    bm.setPosText(posText);
  }
  bm.setStartPos(ptr.toString());
  int pos = ptr.toPoint().y;
  int fh = doc->getDocument()->getFullHeight();
  int percent = fh > 0 ? (int)(pos * (lInt64)10000 / fh) : 0;
  if (percent < 0)
    percent = 0;
  if (percent > 10000)
    percent = 10000;
  bm.setPercent(percent);
  bm.setCommentText(comment);
  // TODO: add security checks: verify return values...
  jclass cls = _env->FindClass(READER_PACKAGE_SIG "/Bookmark");
  jmethodID mid = _env->GetMethodID(cls, "<init>", "()V");
  jobject obj = _env->NewObject(cls, mid);
  CRObjectAccessor acc(_env, obj);
  CRStringField(acc, "startPos").set(bm.getStartPos());
  CRStringField(acc, "endPos").set(bm.getEndPos());
  CRStringField(acc, "titleText").set(bm.getTitleText());
  CRStringField(acc, "posText").set(bm.getPosText());
  CRStringField(acc, "commentText").set(bm.getCommentText());
  CRIntField(acc, "percent").set(bm.getPercent());
  CRIntField(acc, "type").set(bm.getType());
  CRLongField(acc, "timeStamp").set((lInt64)bm.getTimestamp() * 1000);
  return obj;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getPageText_native
 * Signature: (JI)Ljava/lang/String;
 */
JNIEXPORT jstring JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getPageText_1native(
    JNIEnv *_env, jobject _this, jlong instance, jint maxLength) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
#ifdef CR_HAS_POPPLER
  if (wrapper->isPdfDocumentOpened())
    return nullptr;
#endif
  auto *doc = wrapper->getDocView();
  if (!doc->isDocumentOpened())
    return nullptr;
  LVDocViewCallbackJNIBridge callback(_env, doc, _this);
  doc->getMutex().lock();
  LVRef<ldomXRange> range = doc->getPageDocumentRange(-1);
  doc->getMutex().unlock();
  if (range.isNull())
    return nullptr;
  CRJNIEnv env(_env);
  return env.toJavaString(range->getRangeText('\n', maxLength));
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getPositionProps_native
 * Signature:
 * (Ljava/lang/String;Z)Lorg.eu.nl.syu.yareader/PositionProperties;
 */
JNIEXPORT jobject JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getPositionProps_1native(
    JNIEnv *_env, jobject _this, jlong instance, jstring _path,
    jboolean extInfo) {
  CRJNIEnv env(_env);
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
#ifdef CR_HAS_POPPLER
  if (wrapper->isPdfDocumentOpened()) {
    auto *pdfView = wrapper->getPdfView();
    jclass cls = _env->FindClass(MODELS_PACKAGE_SIG "/PositionProperties");
    jmethodID mid = _env->GetMethodID(cls, "<init>", "()V");
    jobject obj = _env->NewObject(cls, mid);
    CRObjectAccessor v(_env, obj);
    int pageNo = pdfView->getCurrentPage();
    int pageCount = pdfView->getPageCount();
    // Page turn animations need the real size in pixels
    const int width = std::max(1, pdfView->getWidth());
    const int height = std::max(1, pdfView->getHeight());
    CRIntField(v, "x").set(pdfView->getScrollX());
    CRIntField(v, "y").set(pageNo * height + pdfView->getScrollY());
    CRIntField(v, "fullHeight").set(std::max(1, pageCount) * height);
    CRIntField(v, "pageHeight").set(height);
    CRIntField(v, "pageWidth").set(width);
    CRIntField(v, "pageNo").set(pageNo);
    CRIntField(v, "pageCount").set(pageCount);
    CRIntField(v, "pageMode").set(1);
    CRIntField(v, "charCount").set(0);
    CRIntField(v, "imageCount").set(0);
    CR_UNUSED3(env, _path, extInfo);
    return obj;
  }
#endif
  auto *doc = wrapper->getDocView();
  if (!doc->isDocumentOpened())
    CRLog::warn("getPositionProps_native: document is not opened");

  jclass cls = _env->FindClass(MODELS_PACKAGE_SIG "/PositionProperties");
  jmethodID mid = _env->GetMethodID(cls, "<init>", "()V");
  jobject obj = _env->NewObject(cls, mid);

  LVDocViewCallbackJNIBridge callback(_env, doc, _this);

  lString32 str = env.fromJavaString(_path);
  ldomXPointer bm;
  bool useCurPos; // use current Y position for scroll view mode
  doc->checkPos();
  if (!str.empty()) {
    bm = doc->getDocument()->createXPointer(str);
  } else {
    useCurPos = doc->getViewMode() == DVM_SCROLL;
    if (!useCurPos) {
      // For page turn command 'extInfo' must be 'false' for maximum speed.
      // For bookmarking 'extInfo' must be 'true' for more accurate result (y
      // position).
      bm = doc->getBookmark(extInfo);
      if (bm.isNull()) {
        CRLog::error(
            "getPositionPropsInternal: Cannot get current position bookmark");
      }
    }
  }
  CRObjectAccessor v(_env, obj);
  lvPoint pt = !bm.isNull() ? bm.toPoint() : lvPoint(0, doc->GetPos());
  CRIntField(v, "x").set(pt.x);
  CRIntField(v, "y").set(pt.y);
  CRIntField(v, "fullHeight").set(doc->GetFullHeight());
  CRIntField(v, "pageHeight").set(doc->GetHeight());
  CRIntField(v, "pageWidth").set(doc->GetWidth());
  CRIntField(v, "pageNo").set(doc->getCurPage());
  CRIntField(v, "pageCount").set(doc->getPageCount());
  CRIntField(v, "pageMode")
      .set(doc->getViewMode() == DVM_PAGES ? doc->getVisiblePageCount() : 0);
  if (extInfo) {
    // In some cases, function LVDocView::getPageDocumentRange() is rather slow,
    // so if we don't need these fields 'charCount' and 'imageCount' in the
    // returned result, we just don't call this function. In this case,
    // 'extInfo' must be 'false'.
    doc->getMutex().lock();
    LVRef<ldomXRange> range = doc->getPageDocumentRange(-1);
    doc->getMutex().unlock();
    lString32 text;
    if (!range.isNull())
      text = range->getRangeText();
    int charCount = 0;
    for (int i = 0; i < text.length(); i++) {
      lChar32 ch = text[i];
      if (ch >= '0')
        charCount++;
    }
    CRIntField(v, "charCount").set(charCount);
    CRIntField(v, "imageCount").set(doc->getPageImageCount(range));
  } else {
    CRIntField(v, "charCount").set(0);
    CRIntField(v, "imageCount").set(0);
  }
  return obj;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getAvgTextLineHeight_native
 * Signature: (J)I
 */
JNIEXPORT jint JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getAvgTextLineHeight_1native(
    JNIEnv *, jobject, jlong instance) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  return doc->getAvgTextLineHeight();
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    checkLink_native
 * Signature: (JIII)Ljava/lang/String;
 */
JNIEXPORT jstring JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_checkLink_1native(
    JNIEnv *env_, jobject, jlong instance, jint x, jint y, jint delta) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  CRJNIEnv env(env_);
  lString32 link;
  for (int r = 0; r <= delta; r += 5) {
    link = wrapper->getLink(x, y, r);
    if (!link.empty())
      return env.toJavaString(link);
  }
  return nullptr;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    checkBookmark_native
 * Signature: (JIILorg.eu.nl.syu.yareader/Bookmark;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_checkBookmark_1native(
    JNIEnv *env_, jobject, jlong instance, jint x, jint y, jobject bmk) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  CRObjectAccessor acc(env_, bmk);
  // CRLog::trace("checkBookmark_native(%d, %d)", x, y);
  CRBookmark *found = doc->findBookmarkByPoint(lvPoint(x, y));
  if (!found)
    return JNI_FALSE;
  // CRLog::trace("checkBookmark_native - found bookmark of type %d",
  // found->getType());
  CRIntField(acc, "type").set(found->getType());
  CRIntField(acc, "percent").set(found->getPercent());
  CRStringField(acc, "startPos").set(found->getStartPos());
  CRStringField(acc, "endPos").set(found->getEndPos());
  CRStringField(acc, "titleText").set(found->getTitleText());
  CRStringField(acc, "posText").set(found->getPosText());
  CRStringField(acc, "commentText").set(found->getCommentText());
  CRLongField(acc, "timeStamp").set(found->getTimestamp() * 1000);
  return JNI_TRUE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getEmbeddedImage_native
 * Signature: (JIILorg/eu/nl/syu/yareader/engine/PixelAllocator;)Lorg/eu/nl/syu/yareader/engine/PixelTarget;
 */
JNIEXPORT jobject JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getEmbeddedImage_1native(
    JNIEnv *env_, jobject, jlong instance, jint x, jint y, jobject allocator) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  LVImageSourceRef image = doc->getImageByPoint(lvPoint(x, y));
  if (image.isNull())
    return nullptr;
  int width = image->GetWidth();
  int height = image->GetHeight();
  if (width < 8 || height < 8)
    return nullptr;
  // TODO: if image is too big make it with reduced size (pass max size as
  // function argument)
  jobject target = PixelTargetLock::allocate(env_, allocator, width, height);
  PixelTargetLock lock(env_, target);
  if (lock.buf() == nullptr)
    return nullptr;
  lock.buf()->Draw(image, 0, 0, width, height, false);
  return target;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    goLink_native
 * Signature: (JLjava/lang/String;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_goLink_1native(
    JNIEnv *env_, jobject, jlong instance, jstring link_) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  CRJNIEnv env(env_);
  lString32 link = env.fromJavaString(link_);
  bool res = doc->goLink(link, true);
  return res ? JNI_TRUE : JNI_FALSE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    goToPosition_native
 * Signature: (JLjava/lang/String;Z)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_goToPosition_1native(
    JNIEnv *env_, jobject this_, jlong instance, jstring jxPath,
    jboolean saveToHistory) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  CRJNIEnv env(env_);
#ifdef CR_HAS_POPPLER
  if (wrapper->isPdfDocumentOpened()) {
    // See getCurrentPageBookmark_native()
    const lString32 position = env.fromJavaString(jxPath);
    int pageNo = 0;
    if (!position.startsWith(PDF_POSITION_PREFIX) ||
        !position.substr(PDF_POSITION_PREFIX_LEN).atoi(pageNo))
      return JNI_FALSE;
    wrapper->getPdfView()->processCommand(DCMD_GO_PAGE, pageNo);
    return JNI_TRUE;
  }
#endif
  if (!doc->isDocumentOpened())
    return JNI_FALSE;
  LVDocViewCallbackJNIBridge callback(env_, doc, this_);
  lString32 xPath = env.fromJavaString(jxPath);
  ldomXPointer bm = doc->getDocument()->createXPointer(xPath);
  if (bm.isNull())
    return JNI_FALSE;
  if (saveToHistory)
    doc->savePosToNavigationHistory();
  doc->goToBookmark(bm);
  return JNI_TRUE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getSettings_native
 * Signature: (JLjava/util/Properties;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getSettings_1native(
    JNIEnv *env_, jobject, jlong instance, jobject jprops) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  CRJNIEnv env(env_);
  CRPropRef props = doc->propsGetCurrent();
  return env.toJavaProperties(jprops, props) ? JNI_TRUE : JNI_FALSE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    applySettings_native
 * Signature: (JLjava/util/Properties;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_applySettings_1native(
    JNIEnv *env_, jobject this_, jlong instance, jobject jProps) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  CRJNIEnv env(env_);
  LVDocViewCallbackJNIBridge callback(env_, doc, this_);
  CRPropRef props = env.fromJavaProperties(jProps);
  if (wrapper->isForcedScrollViewMode()) {
    int intValue;
    if (props->getInt(PROP_PAGE_VIEW_MODE, intValue)) {
      LVDocViewMode viewMode = (LVDocViewMode)intValue;
      wrapper->setPendingViewMode(viewMode);
    }
  }
  doc->propsUpdateDefaults(props);
  if (wrapper->isForcedScrollViewMode()) {
    // Remove PROP_PAGE_VIEW_MODE property
    CRPropRef tmpProps = LVCreatePropsContainer();
    for (int i = 0; i < props->getCount(); i++) {
      const char *name = props->getName(i);
      if (0 != lStr_cmp(name, PROP_PAGE_VIEW_MODE))
        tmpProps->setString(name, props->getValue(i));
    }
    props = tmpProps;
  }
  // CRPropRef oldProps = doc->propsGetCurrent();
  // CRPropRef diff = oldProps ^ props;
  // CRPropRef unknown = doc->propsApply(diff);
  CRPropRef unknown = doc->propsApply(props);
  CRLog::trace("applySettings_native - done");
  return JNI_TRUE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setBatteryState_native
 * Signature: (JIII)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setBatteryState_1native(
    JNIEnv *, jobject, jlong instance, jint batteryState, jint batteryCharger,
    jint chargeLevel) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  doc->setBatteryState(batteryState, batteryCharger, chargeLevel);
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    isTimeChanged_native
 * Signature: (J)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_isTimeChanged_1native(
    JNIEnv *, jobject, jlong instance) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  return doc->isTimeChanged() ? JNI_TRUE : JNI_FALSE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    updateCache_native
 * Signature: (JJ)I
 */
JNIEXPORT jint JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_updateCache_1native(
    JNIEnv *, jobject, jlong instance, jlong timeout) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  return wrapper->updateCache(timeout);
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    cancelLongCachingOperation_1native
 * Signature: (J)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_cancelLongCachingOperation_1native(
    JNIEnv *, jobject, jlong instance) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  return wrapper->cancelLongCachingOperation();
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    updateBookInfo_native
 * Signature: (JLorg.eu.nl.syu.yareader/BookInfo;)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_updateBookInfo_1native(
    JNIEnv *env_, jobject this_, jlong instance, jobject jinfo) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
#ifdef CR_HAS_POPPLER
  if (wrapper->isPdfDocumentOpened()) {
    updatePdfBookInfo(env_, jinfo, wrapper->getPdfView());
    return;
  }
#endif
  auto *doc = wrapper->getDocView();
  if (!doc->isDocumentOpened()) {
    CRLog::warn("updateBookInfo_native(): document is not open!");
    return;
  }
  CRJNIEnv env(env_);
  LVDocViewCallbackJNIBridge callback(env_, doc, this_);
  env.updateBookInfo(jinfo, doc);
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getLoadedFile_native
 * Signature: (JLorg/eu/nl/syu/yareader/engine/LoadedFile;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getLoadedFile_1native(
    JNIEnv *env_, jobject, jlong instance, jobject jfile) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  CRObjectAccessor file(env_, jfile);
#ifdef CR_HAS_POPPLER
  if (wrapper->isPdfDocumentOpened()) {
    CRLongField(file, "size").set((jlong)wrapper->getPdfView()->getFileSize());
    return JNI_TRUE;
  }
#endif
  auto *doc = wrapper->getDocView();
  if (!doc->isDocumentOpened())
    return JNI_FALSE;
  CRPropRef props = doc->getDocProps();
  if (props.isNull())
    return JNI_FALSE;
  CRLongField(file, "size").set(props->getInt64Def(DOC_PROP_FILE_SIZE, 0));
  if (!props->getStringDef(DOC_PROP_ARC_NAME, "").empty()) {
    CRStringField(file, "entryInArchive")
        .set(props->getStringDef(DOC_PROP_FILE_NAME, ""));
    CRLongField(file, "packedSize")
        .set(props->getInt64Def(DOC_PROP_FILE_PACK_SIZE, 0));
    CRLongField(file, "archiveSize")
        .set(props->getInt64Def(DOC_PROP_ARC_SIZE, 0));
  }
  return JNI_TRUE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    createDefaultDocument_native
 * Signature: (JLjava/lang/String;Ljava/lang/String;)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_createDefaultDocument_1native(
    JNIEnv *env_, jobject, jlong instance, jstring title, jstring message) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  CRJNIEnv env(env_);
  lString32 title_str = env.fromJavaString(title);
  lString32 message_str = env.fromJavaString(message);
  doc->createDefaultDocument(title_str, message_str);
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setPageBackgroundTexture_1native
 * Signature: (J[BZ)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setPageBackgroundTexture_1native(
    JNIEnv *env_, jobject, jlong instance, jbyteArray jdata, jboolean tiled) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  CRJNIEnv env(env_);
  LVImageSourceRef img;
  if (jdata != nullptr) {
    LVStreamRef stream = env.jbyteArrayToStream(jdata);
    if (!stream.isNull()) {
      img = LVCreateStreamImageSource(stream);
    }
  }
  doc->setBackgroundImage(img, tiled);
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getTOC_native
 * Signature: (J)Lorg.eu.nl.syu.yareader/DocumentTOCItem;
 */
JNIEXPORT jobject JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getTOC_1native(
    JNIEnv *env_, jobject _this, jlong instance) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  CRJNIEnv env(env_);
  if (!doc->isDocumentOpened())
    return nullptr;
  LVDocViewCallbackJNIBridge callback(env_, doc, _this);
  return env.toJavaTOCItem(doc->getToc());
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    canGoBack_native
 * Signature: (J)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_canGoBack_1native(
    JNIEnv *, jobject, jlong instance) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  return doc->canGoBack() ? JNI_TRUE : JNI_FALSE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getBookCoverData_native
 * Signature: (J)[B
 */
JNIEXPORT jbyteArray JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getBookCoverData_1native(
    JNIEnv *env_, jobject, jlong instance) {
  CRJNIEnv env(env_);
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *doc = wrapper->getDocView();
  jbyteArray array = nullptr;
  if (doc && doc->isDocumentOpened()) {
    LVStreamRef imgStream = doc->getBookCoverImageStream();
    if (!imgStream.isNull())
      array = env.streamToJByteArray(imgStream);
  }
  return array;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getSelection_native
 * Signature: (JLorg.eu.nl.syu.yareader/Selection;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getSelection_1native(
    JNIEnv *env_, jobject, jlong instance, jobject jSelection) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  if (!docView->isDocumentOpened()) {
    CRLog::debug("getSelection_native: document is not opened");
    return JNI_FALSE;
  }
  ldomXRangeList &selections = docView->getDocument()->getSelections();
  if (selections.length() > 0) {
    ldomXRange currSel;
    currSel = *selections[0];
    if (!currSel.isNull()) {
      CRObjectAccessor selAcc(env_, jSelection);
      CRStringField sel_startPos(selAcc, "startXPtr");
      CRStringField sel_endPos(selAcc, "endXPtr");
      CRStringField sel_text(selAcc, "text");
      CRStringField sel_chapter(selAcc, "chapter");
      CRObjectField sel_startHandleWndPos(selAcc, "startHandleWndPos",
                                          "L" ENGINE_PACKAGE_SIG "/PagePoint;");
      CRObjectField sel_endHandleWndPos(selAcc, "endHandleWndPos",
                                        "L" ENGINE_PACKAGE_SIG "/PagePoint;");
      CRObjectField sel_startHandleDocPos(selAcc, "startHandleDocPos",
                                          "L" ENGINE_PACKAGE_SIG "/PagePoint;");
      CRObjectField sel_endHandleDocPos(selAcc, "endHandleDocPos",
                                        "L" ENGINE_PACKAGE_SIG "/PagePoint;");
      jobject jStartHandleWndPos = sel_startHandleWndPos.get();
      jobject jEndHandleWndPos = sel_endHandleWndPos.get();
      jobject jStartHandleDocPos = sel_startHandleDocPos.get();
      jobject jEndHandleDocPos = sel_endHandleDocPos.get();
      CRObjectAccessor startHandleWndPosAcc(env_, jStartHandleWndPos);
      CRObjectAccessor endHandleWndPosAcc(env_, jEndHandleWndPos);
      CRObjectAccessor startHandleDocPosAcc(env_, jStartHandleDocPos);
      CRObjectAccessor endHandleDocPosAcc(env_, jEndHandleDocPos);
      CRIntField startHandleWndPos_x(startHandleWndPosAcc, "x");
      CRIntField startHandleWndPos_y(startHandleWndPosAcc, "y");
      CRIntField endHandleWndPos_x(endHandleWndPosAcc, "x");
      CRIntField endHandleWndPos_y(endHandleWndPosAcc, "y");
      CRIntField startHandleDocPos_x(startHandleDocPosAcc, "x");
      CRIntField startHandleDocPos_y(startHandleDocPosAcc, "y");
      CRIntField endHandleDocPos_x(endHandleDocPosAcc, "x");
      CRIntField endHandleDocPos_y(endHandleDocPosAcc, "y");
      CRIntField sel_percent(selAcc, "percent");
      sel_startPos.set(currSel.getStart().toString());
      sel_endPos.set(currSel.getEnd().toString());
      lvRect startRect;
      lvRect endRect;
      currSel.getStart().getRect(startRect);
      currSel.getEnd().getRect(endRect);
      lvPoint startHandle(startRect.left, startRect.bottom);
      lvPoint endHandle(endRect.right, endRect.bottom);
      startHandleDocPos_x.set(startHandle.x);
      startHandleDocPos_y.set(startHandle.y);
      endHandleDocPos_x.set(endHandle.x);
      endHandleDocPos_y.set(endHandle.y);
      // At the bottom of their lines. That of the last line would belong to the next page otherwise
      docView->docToWindowPoint(startHandle, true);
      docView->docToWindowPoint(endHandle, true);
      startHandleWndPos_x.set(startHandle.x);
      startHandleWndPos_y.set(startHandle.y);
      endHandleWndPos_x.set(endHandle.x);
      endHandleWndPos_y.set(endHandle.y);
      int page = docView->getBookmarkPage(currSel.getStart());
      int pages = docView->getPageCount();
      lString32 titleText;
      lString32 posText;
      docView->getBookmarkPosText(currSel.getStart(), titleText, posText);
      int percent = 0;
      if (pages > 1)
        percent = 10000 * page / (pages - 1);
      lString32 selText = currSel.getRangeText('\n', 8192);
      sel_percent.set(percent);
      sel_text.set(selText);
      sel_chapter.set(titleText);
      return JNI_TRUE;
    }
  }
  return JNI_FALSE;
}

/// whether a place is between two letters of a word
static bool isInsideWord(ldomXPointerEx place) {
  if (!place.isText() || place.getOffset() <= 0 || place.getOffset() >= place.getNode()->getText().length())
    return false;
  return place.isVisibleWordChar() && !place.isVisibleWordStart() && !place.isVisibleWordEnd();
}

static bool isSpace(lChar32 ch) {
  return ch <= ' ' || ch == 0xA0 || (ch >= 0x2000 && ch <= 0x200B) || ch == 0x202F || ch == 0x3000;
}

/// Words that are selected in part become whole, and spaces around them are
/// left out. If there is nothing but a space, it becomes the word next to it
static void toWholeWords(ldomXRange &range) {
  ldomXPointerEx start = range.getStart();
  ldomXPointerEx end = range.getEnd();
  if (isInsideWord(start)) {
    start.prevVisibleWordStart();
  } else if (start.isText()) {
    lString32 text = start.getNode()->getText();
    int offset = start.getOffset();
    while (offset < text.length() && isSpace(text[offset]))
      offset++;
    start.setOffset(offset);
  }
  if (isInsideWord(end)) {
    end.nextVisibleWordEnd();
  } else if (end.isText()) {
    lString32 text = end.getNode()->getText();
    int offset = end.getOffset();
    while (offset > 0 && offset <= text.length() && isSpace(text[offset - 1]))
      offset--;
    end.setOffset(offset);
  }
  if (start.compare(end) >= 0) {
    start = range.getStart();
    if (!start.isVisibleWordStart() && !start.prevVisibleWordStart(true)) {
      // Before the first word of a paragraph
      start = range.getStart();
      if (!start.nextVisibleWordEnd(true) || !start.prevVisibleWordStart(true))
        return;
    }
    end = start;
    end.nextVisibleWordEnd(true);
  }
  range.setStart(start);
  range.setEnd(end);
}

/// The engine doesn't draw it: whoever shows the page does, so that it needn't
/// be drawn again for each move of a finger
static bool selectRange(LVDocView *docView, ldomXRange &range, bool isWholeWords) {
  if (range.getStart().isNull() || range.getEnd().isNull())
    return false;
  if (isWholeWords)
    toWholeWords(range);
  if (range.isNull())
    return false;
  range.setFlags(0);
  docView->selectRange(range);
  return true;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    selectText_native
 * Signature: (JIIIIZ)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_selectText_1native(
    JNIEnv *, jobject, jlong instance, jint start_x, jint start_y, jint end_x,
    jint end_y, jboolean sticky_bounds) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  if (!docView->isDocumentOpened()) {
    CRLog::debug("selectText_native: document is not opened");
    return JNI_FALSE;
  }
  ldomXPointer start = docView->getNodeByPoint(lvPoint(start_x, start_y));
  ldomXPointer end = docView->getNodeByPoint(lvPoint(end_x, end_y));
  if (start.isNull() || end.isNull())
    return JNI_FALSE;
  ldomXRange range(start, end);
  range.sort();
  return selectRange(docView, range, sticky_bounds) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_extendSelection_1native(
    JNIEnv *env_, jobject, jlong instance, jstring jFrom, jstring jTo, jint x,
    jint y, jboolean sticky_bounds) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  if (!docView->isDocumentOpened())
    return JNI_FALSE;
  CRJNIEnv env(env_);
  ldomDocument *doc = docView->getDocument();
  ldomXPointerEx from(doc->createXPointer(env.fromJavaString(jFrom)));
  ldomXPointerEx to(doc->createXPointer(env.fromJavaString(jTo)));
  ldomXPointerEx place(docView->getNodeByPoint(lvPoint(x, y)));
  if (from.isNull() || to.isNull() || place.isNull())
    return JNI_FALSE;
  // What is between the place and the far end of that which stays
  bool isBefore = place.compare(from) < 0;
  ldomXRange range(isBefore ? place : from, isBefore ? to : place);
  if (!isBefore && place.compare(to) < 0)
    range.setEnd(to);
  return selectRange(docView, range, sticky_bounds) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jintArray JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getSelectionPlaces_1native(
    JNIEnv *env_, jobject, jlong instance) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  LVArray<jint> places;
  if (docView->isDocumentOpened()) {
    ldomXRangeList &selections = docView->getDocument()->getSelections();
    LVArray<lvRect> lines;
    if (selections.length() > 0 && !selections[0]->isNull())
      selections[0]->getSegmentRects(lines);
    int height = docView->GetHeight();
    for (int i = 0; i < lines.length(); i++) {
      lvPoint corner(lines[i].left, lines[i].top);
      // Not on a page that is shown
      if (!docView->docToWindowPoint(corner))
        continue;
      int bottom = corner.y + lines[i].height();
      if (bottom <= 0 || corner.y >= height)
        continue;
      places.add(corner.x);
      places.add(corner.y);
      places.add(corner.x + lines[i].width());
      places.add(bottom);
    }
  }
  jintArray res = env_->NewIntArray(places.length());
  if (nullptr != res && places.length() > 0)
    env_->SetIntArrayRegion(res, 0, places.length(), places.get());
  return res;
}

/// whether a <br> is right before the text
static bool isAfterBreak(ldomNode *text, ldomNode *block) {
  for (ldomNode *node = text; node && node != block; node = node->getParentNode()) {
    int index = node->getNodeIndex();
    if (index > 0) {
      ldomNode *before = node->getParentNode()->getChildNode(index - 1);
      return before && before->isElement() && before->getNodeId() == el_br;
    }
  }
  return false;
}

/// whether the book begins this paragraph a little to the right, and nothing of
/// it is before the place
static bool isIndentedStart(const ldomXPointerEx &place, ldomNode *block) {
  if (!block || block->getStyle().isNull())
    return false;
  css_length_t indent = block->getStyle()->text_indent;
  // The lowest bit: all lines but the first one
  if (indent.value <= 0 || (indent.value & 1))
    return false;
  ldomXPointerEx before(place);
  return !before.prevVisibleWordStart(true);
}

/// Each paragraph begins with a line break (1: the next line of the same one)
/// and, if it is in the middle of the page, 2, or if its first line is indented,
/// 4. 3 and a digit are before text in another style: 1 italic, 2 bold, 4 raised
JNIEXPORT jstring JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getSelectionText_1native(
    JNIEnv *env_, jobject, jlong instance, jint most) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  lString32 text;
  if (docView->isDocumentOpened() && docView->getDocument()->getSelections().length() > 0) {
    ldomXRange range(*docView->getDocument()->getSelections()[0]);
    // Nobody wants to show others half a word
    toWholeWords(range);
    ldomXPointerEx end = range.getEnd();
    ldomXPointerEx pos = range.getStart();
    ldomNode *block = NULL;
    int styleBefore = 0;
    bool isThere = !pos.isNull() && !end.isNull() && (pos.isText() || pos.nextText());
    for (; isThere && pos.compare(end) < 0 && text.length() < most; isThere = pos.nextText()) {
      ldomNode *node = pos.getNode();
      ldomNode *parent = node->getParentNode();
      if (!pos.isVisible() || !parent)
        continue;
      lString32 part = node->getText();
      if (node == end.getNode())
        part = part.substr(0, end.getOffset());
      part = part.substr(pos.getOffset());
      ldomNode *itsBlock = pos.getFinalNode();
      if (itsBlock != block) {
        if (part.empty() || part == U" ")
          continue;
        block = itsBlock;
        styleBefore = 0;
        text << U"\n";
        if (block && !block->getStyle().isNull() && block->getStyle()->text_align == css_ta_center)
          text << lChar32(2);
        else if (isIndentedStart(pos, block))
          text << lChar32(4);
      } else if (isAfterBreak(node, block)) {
        text << lChar32(1);
      }
      css_style_ref_t style = parent->getStyle();
      int now = 0;
      if (!style.isNull()) {
        if (style->font_style == css_fs_italic || style->font_style == css_fs_oblique)
          now |= 1;
        if (style->font_weight == css_fw_bold || style->font_weight == css_fw_bolder ||
            (style->font_weight >= css_fw_600 && style->font_weight <= css_fw_900))
          now |= 2;
        if (style->vertical_align.type == css_val_unspecified && style->vertical_align.value == css_va_super)
          now |= 4;
      }
      if (now != styleBefore) {
        text << lChar32(3) << lChar32('0' + now);
        styleBefore = now;
      }
      text << part;
    }
  }
  CRJNIEnv env(env_);
  return env.toJavaString(text);
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    clearSelection_native
 * Signature: (J)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_clearSelection_1native(
    JNIEnv *, jobject, jlong instance) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  if (!docView->isDocumentOpened()) {
    CRLog::debug("clearSelection_native: document is not opened");
    return JNI_FALSE;
  }
  bool wasDrawn = docView->getMarkedRanges()->length() > 0;
  docView->clearSelection();
  return wasDrawn ? JNI_TRUE : JNI_FALSE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    docToWindowPoint_native
 * Signature: (JLorg/eu/nl/syu/yareader/engine/PagePoint;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_docToWindowPoint_1native(
    JNIEnv *env_, jobject, jlong instance, jobject jPoint) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  if (!docView->isDocumentOpened()) {
    CRLog::debug("docToWindowPoint_native: document is not opened");
    return JNI_FALSE;
  }
  CRObjectAccessor pointAcc(env_, jPoint);
  CRIntField point_x(pointAcc, "x");
  CRIntField point_y(pointAcc, "y");
  lvPoint point(point_x.get(), point_y.get());
  if (!docView->docToWindowPoint(point, true))
    return JNI_FALSE;
  point_x.set(point.x);
  point_y.set(point.y);
  return JNI_TRUE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setBookmarks_native
 * Signature: (J[Lorg.eu.nl.syu.yareader/Bookmark;)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setBookmarks_1native(
    JNIEnv *env_, jobject, jlong instance, jobjectArray jbookmarks) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  if (!docView->isDocumentOpened()) {
    CRLog::debug("setBookmarks_native: document is not opened");
    return;
  }
  LVPtrVector<CRBookmark> bookmarks;
  if (nullptr != jbookmarks) {
    jsize len = env_->GetArrayLength(jbookmarks);
    for (int i = 0; i < len; i++) {
      jobject obj = env_->GetObjectArrayElement(jbookmarks, i);
      CRObjectAccessor bmkAcc(env_, obj);
      CRIntField type(bmkAcc, "type");
      CRIntField percent(bmkAcc, "percent");
      CRStringField startPos(bmkAcc, "startPos");
      CRStringField endPos(bmkAcc, "endPos");
      CRStringField titleText(bmkAcc, "titleText");
      CRStringField posText(bmkAcc, "posText");
      CRStringField commentText(bmkAcc, "commentText");
      CRLongField timestamp(bmkAcc, "timeStamp");
      CRBookmark *bookmark = new CRBookmark(startPos.get(), endPos.get());
      bookmark->setType(type.get());
      bookmark->setPercent(percent.get());
      bookmark->setTitleText(titleText.get());
      bookmark->setPosText(posText.get());
      bookmark->setCommentText(commentText.get());
      bookmark->setTimestamp((time_t)(timestamp.get() / 1000));
      bookmarks.add(bookmark);
      env_->DeleteLocalRef(obj);
    }
  }
  docView->setBookmarkList(bookmarks);
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setForceScrollViewMode_native
 * Signature: (JZ)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setForceScrollViewMode_1native(
    JNIEnv *, jobject, jlong instance, jboolean value) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  if (!docView->isDocumentOpened()) {
    CRLog::debug("setForceScrollViewMode_native: document is not opened");
    return JNI_FALSE;
  }
  return wrapper->setForceScrollViewMode(value) ? JNI_TRUE : JNI_FALSE;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setDecimalPointChar_native
 * Signature: (JC)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setDecimalPointChar_1native(
    JNIEnv *, jobject, jlong instance, jchar jChar) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  docView->setDecimalPointChar((lChar32)jChar);
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    applyPageInsets_native
 * Signature: (JIIIIZ)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_applyPageInsets_1native(
    JNIEnv *, jobject, jlong instance, jint left, jint top, jint right,
    jint bottom, jboolean allowPageHeaderOverlap) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  lvInsets insets = lvInsets(left, top, right, bottom);
  docView->setPageInsets(insets, allowPageHeaderOverlap);
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setScreenShape_native
 * Signature: (J[I[I)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setScreenShape_1native(
    JNIEnv *env, jobject, jlong instance, jintArray corners,
    jintArray cutouts) {
  std::vector<jint> cornerValues(env->GetArrayLength(corners));
  env->GetIntArrayRegion(corners, 0, (jsize)cornerValues.size(),
                         cornerValues.data());
  std::vector<jint> cutoutValues(env->GetArrayLength(cutouts));
  env->GetIntArrayRegion(cutouts, 0, (jsize)cutoutValues.size(),
                         cutoutValues.data());
  LVScreenShape shape;
  for (size_t i = 0; i < LVScreenShape::CORNER_COUNT &&
                     i * 3 + 2 < cornerValues.size();
       i++) {
    shape.corners[i].x = cornerValues[i * 3];
    shape.corners[i].y = cornerValues[i * 3 + 1];
    shape.corners[i].radius = cornerValues[i * 3 + 2];
  }
  for (size_t i = 0; i + 3 < cutoutValues.size(); i += 4)
    shape.cutouts.push_back(lvRect(cutoutValues[i], cutoutValues[i + 1],
                                   cutoutValues[i + 2], cutoutValues[i + 3]));
  ((LVDocViewWrapperPrivate *)instance)->getDocView()->setScreenShape(shape);
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setShownDetails_native
 * Signature: (JLjava/lang/String;Ljava/lang/String;)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setShownDetails_1native(
    JNIEnv *env_, jobject, jlong instance, jstring title, jstring authors) {
  CRJNIEnv env(env_);
  ((LVDocViewWrapperPrivate *)instance)
      ->getDocView()
      ->setShownDetails(env.fromJavaString(title), env.fromJavaString(authors));
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    setStatusAccentColor_native
 * Signature: (JI)V
 */
JNIEXPORT void JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_setStatusAccentColor_1native(
    JNIEnv *, jobject, jlong instance, jint color) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  // The highest byte of a colour is its transparency in the engine
  wrapper->getDocView()->setStatusAccentColor((lUInt32)color & 0xFFFFFF);
}

static ldomXPointerEx &moveXPtrLeftOrToSentenceStart(ldomXPointerEx &xptr,
                                                     int max_hops,
                                                     bool *at_start = nullptr) {
  if (nullptr != at_start)
    *at_start = false;
  if (xptr.isNull())
    return xptr;
  if (!xptr.isText() && !xptr.nextVisibleText() && !xptr.prevVisibleText())
    return xptr;
  for (int i = 0; i < max_hops; i++) {
    if (xptr.isSentenceStart()) {
      if (nullptr != at_start)
        *at_start = true;
      break;
    }
    if (!xptr.prevVisibleWordStartInSentence(true))
      return xptr;
  }
  return xptr;
}

static ldomXPointerEx &moveXPtrRightOrToSentenceEnd(ldomXPointerEx &xptr,
                                                    int max_hops,
                                                    bool *at_end = nullptr) {
  if (nullptr != at_end)
    *at_end = false;
  if (xptr.isNull())
    return xptr;
  if (!xptr.isText() && !xptr.nextVisibleText() && !xptr.prevVisibleText())
    return xptr;
  for (int i = 0; i < max_hops; i++) {
    if (xptr.isSentenceEnd()) {
      if (nullptr != at_end)
        *at_end = true;
      break;
    }
    if (!xptr.nextVisibleWordEndInSentence(true))
      break;
  }
  return xptr;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    findTextAll_native
 * Signature:
 * (JLjava/lang/String;ZI)[Lorg.eu.nl.syu.yareader/SearchResultItem;
 */
JNIEXPORT jobjectArray JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_findTextAll_1native(
    JNIEnv *env_, jobject, jlong instance, jstring text,
    jboolean caseSensitivity, jint maxCount) {
  CRJNIEnv env(env_);
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  if (!docView->isDocumentOpened()) {
    CRLog::error("findText_native: document is not opened!");
    return nullptr;
  }
  docView->checkRender();
  auto doc = docView->getDocument();
  auto pattern = env.fromJavaString(text);
  LVArray<ldomWord> words;
  bool res = doc->findText(pattern, !caseSensitivity, false, -1, -1, words,
                           maxCount, 0);
  if (res) {
    jclass pjcSearchResultItem =
        env->FindClass(READER_PACKAGE_SIG "/SearchResultItem");
    if (nullptr == pjcSearchResultItem)
      return nullptr;
    jmethodID pjmSearchResultItem_Ctor =
        env->GetMethodID(pjcSearchResultItem, "<init>",
                         "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/"
                         "String;Ljava/lang/String;III)V");
    if (nullptr == pjmSearchResultItem_Ctor)
      return nullptr;
    int count = words.length();
    jobjectArray jarray =
        env->NewObjectArray(count, pjcSearchResultItem, nullptr);
    for (int i = 0; i < count; i++) {
      const ldomWord &word = words[i];
      bool at_sentence_start = false;
      bool at_sentence_end = false;
      lString32 titleText;
      lString32 posText;
      ldomXPointerEx xptr1 = word.getStartXPointer();
      ldomXPointerEx xptr2 = word.getEndXPointer();
      ldomXPointer xxptr1(xptr1.getNode(), xptr1.getOffset());
      if (!docView->getBookmarkPosText(xxptr1, titleText, posText)) {
        CRLog::debug("failed to get title for search fragment: xptr=%s",
                     LCSTR(xxptr1.toString()));
      }
      jstring jtitle = env.toJavaString(titleText);
      jstring jxptr1 = env.toJavaString(xptr1.toString());
      jstring jxptr2 = env.toJavaString(xptr2.toString());
      int ypos = xptr1.toPoint().y;
      // move xptr1 left to few words or to sentence begin
      moveXPtrLeftOrToSentenceStart(xptr1, 7, &at_sentence_start);
      // move xptr2 right to few words or to sentence end
      moveXPtrRightOrToSentenceEnd(xptr2, 7, &at_sentence_end);
      ldomXRange range(xptr1, xptr2);
      lString32 textFragment = range.getRangeText();
      if (!at_sentence_start)
        textFragment = cs32("...") + textFragment;
      if (!at_sentence_end)
        textFragment += cs32("...");
      jstring jtext = env.toJavaString(textFragment);
      jint offset;
      jint length;
      if (word.getNode() == xptr1.getNode()) {
        offset = word.getStart() - xptr1.getOffset();
        length = word.getEnd() - word.getStart();
      } else {
        offset = 0;
        length = -1;
      }
      int fh = doc->getFullHeight();
      jint percent = fh > 0 ? (int)(ypos * (lInt64)10000 / fh) : 0;
      if (percent < 0)
        percent = 0;
      if (percent > 10000)
        percent = 10000;
      jobject jitem =
          env->NewObject(pjcSearchResultItem, pjmSearchResultItem_Ctor, jtitle,
                         jtext, jxptr1, jxptr2, offset, length, percent);
      if (nullptr != jitem) {
        env->SetObjectArrayElement(jarray, i, jitem);
        env->DeleteLocalRef(jitem);
      }
      env->DeleteLocalRef(jtitle);
      env->DeleteLocalRef(jtext);
      env->DeleteLocalRef(jxptr1);
      env->DeleteLocalRef(jxptr2);
    }
    return jarray;
  }
  return nullptr;
}

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    selectSearchResult_native
 * Signature: (JLorg.eu.nl.syu.yareader/SearchResultItem;)Z
 */
JNIEXPORT jboolean JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_selectSearchResult_1native(
    JNIEnv *env_, jobject, jlong instance, jobject jitem) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  if (!docView->isDocumentOpened()) {
    CRLog::error("selectSearchResultItem_native: document is not opened!");
    return JNI_FALSE;
  }
  if (nullptr == jitem) {
    CRLog::error("selectSearchResultItem_native: argument can't ne null!");
    return JNI_FALSE;
  }
  auto *doc = docView->getDocument();
  CRObjectAccessor itemAcc(env_, jitem);
  CRStringField startPtrField(itemAcc, "startPtr");
  CRStringField endPtrField(itemAcc, "endPtr");
  lString32 startPtr = startPtrField.get();
  lString32 endPtr = endPtrField.get();
  ldomXPointer xptr1 = doc->createXPointer(startPtr);
  ldomXPointer xptr2 = doc->createXPointer(endPtr);
  if (xptr1.isNull()) {
    CRLog::error("selectSearchResultItem_native: xptr1 is null!");
    return JNI_FALSE;
  }
  if (xptr2.isNull()) {
    CRLog::error("selectSearchResultItem_native: xptr2 is null!");
    return JNI_FALSE;
  }
  docView->clearSelection();
  docView->selectRange(ldomXRange(xptr1, xptr2, 1));
  ldomMarkedRangeList *ranges = docView->getMarkedRanges();
  if (ranges) {
    if (ranges->length() > 0) {
      int pos = ranges->get(0)->start.y;
      docView->SetPos(pos);
    }
  }
  return JNI_TRUE;
}

// Close C linkage for C++ helpers
#ifdef __cplusplus
}
#endif

// Context for image enumeration callback (C++ linkage)
struct EnumImagesJNIContext {
    JNIEnv* env;
    std::vector<cr_image_info_t> images;
};

static void collectImageCallback(const cr_image_info_t& info, void* userData) {
    auto* ctx = (EnumImagesJNIContext*)userData;
    ctx->images.push_back(info);
}

#ifdef __cplusplus
extern "C" {
#endif

/*
 * Class:     org.eu.nl.syu.yareader.engine_LVDocViewWrapper
 * Method:    getDocumentImages_native
 * Signature: (J)[Lorg.eu.nl.syu.yareader/DocumentImage;
 */
JNIEXPORT jobjectArray JNICALL
Java_org_eu_nl_syu_yareader_engine_LVDocViewWrapper_getDocumentImages_1native(
    JNIEnv *env_, jobject, jlong instance) {
  auto *wrapper = (LVDocViewWrapperPrivate *)instance;
  auto *docView = wrapper->getDocView();
  if (nullptr == docView)
    return nullptr;

  // Enumerate images via callback
  EnumImagesJNIContext ctx;
  ctx.env = env_;
  docView->enumerateImages(collectImageCallback, &ctx);

  // Find DocumentImage class and constructor
  jclass jc_DocumentImage = env_->FindClass(MODELS_PACKAGE_SIG "/DocumentImage");
  if (nullptr == jc_DocumentImage)
    return nullptr;
  jmethodID jm_DocImg_Ctor = env_->GetMethodID(jc_DocumentImage, "<init>", "()V");
  if (nullptr == jm_DocImg_Ctor)
    return nullptr;

  // Get field IDs
  jfieldID jf_refName = env_->GetFieldID(jc_DocumentImage, "refName", "Ljava/lang/String;");
  jfieldID jf_width = env_->GetFieldID(jc_DocumentImage, "width", "I");
  jfieldID jf_height = env_->GetFieldID(jc_DocumentImage, "height", "I");
  jfieldID jf_data = env_->GetFieldID(jc_DocumentImage, "data", "[B");
  if (nullptr == jf_refName || nullptr == jf_width || nullptr == jf_height ||
      nullptr == jf_data)
    return nullptr;

  int count = (int)ctx.images.size();
  jobjectArray result = env_->NewObjectArray(count, jc_DocumentImage, nullptr);
  if (nullptr == result)
    return nullptr;

  CRJNIEnv env(env_);
  for (int i = 0; i < count; i++) {
    jobject jimg = env_->NewObject(jc_DocumentImage, jm_DocImg_Ctor);
    if (nullptr == jimg) {
      env_->DeleteLocalRef(result);
      return nullptr;
    }

    // Set refName
    jstring jRefName = env.toJavaString(ctx.images[i].refName);
    env_->SetObjectField(jimg, jf_refName, jRefName);
    env_->DeleteLocalRef(jRefName);

    // Set dimensions
    env_->SetIntField(jimg, jf_width, ctx.images[i].width);
    env_->SetIntField(jimg, jf_height, ctx.images[i].height);

    // Set image data (raw bytes from stream)
    if (!ctx.images[i].stream.isNull()) {
      jbyteArray jData = env.streamToJByteArray(ctx.images[i].stream);
      if (env_->ExceptionCheck()) // out of memory: let the caller see it
        return nullptr;
      env_->SetObjectField(jimg, jf_data, jData);
      env_->DeleteLocalRef(jData);
    }

    env_->SetObjectArrayElement(result, i, jimg);
    env_->DeleteLocalRef(jimg);
  }

  return result;
}

#ifdef __cplusplus
}
#endif
