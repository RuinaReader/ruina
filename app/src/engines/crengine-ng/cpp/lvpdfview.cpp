/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

#include "lvpdfview.h"
#include "lvdocviewcmd_extra.h"

#include <crlog.h>
#include <lvdocviewcmd.h>

#include <lvstreamutils.h>

#include <poppler/cpp/poppler-document.h>
#include <poppler/cpp/poppler-image.h>
#include <poppler/cpp/poppler-page-renderer.h>
#include <poppler/cpp/poppler-page.h>

#include <algorithm>
#include <cmath>
#include <limits>
#include <string>
#include <vector>

// Only the headers of the C++ interface of Poppler are installed, and that has no function for this
class GlobalParams {
public:
  static void setFontDir(const std::string &fontDir);
};

struct LVPdfView::Impl {
  poppler::document *doc;
  poppler::page_renderer renderer;
  int pageCount;
  int currentPage;
  int viewWidth;
  int viewHeight;
  float baseZoom;
  float zoomFactor;
  int scrollX;
  int scrollY;
  lString32 filePath;
  lUInt64 fileSize = 0;
  lString32 fileHash;
  // Poppler does not copy the data: it must live as long as the document
  std::vector<char> data;

  Impl()
      : doc(nullptr), pageCount(0), currentPage(0), viewWidth(0), viewHeight(0),
        baseZoom(1.0f), zoomFactor(1.0f), scrollX(0), scrollY(0) {
    renderer.set_image_format(poppler::image::format_argb32);
    renderer.set_render_hint(poppler::page_renderer::antialiasing, true);
    renderer.set_render_hint(poppler::page_renderer::text_antialiasing, true);
    renderer.set_render_hint(poppler::page_renderer::text_hinting, true);
    renderer.set_paper_color(0xFFFFFFFFu);
  }

  ~Impl() {
    if (doc != nullptr) {
      delete doc;
      doc = nullptr;
    }
  }

  bool isOpened() const { return doc != nullptr && pageCount > 0; }

  double effectiveZoom() const { return (double)baseZoom * (double)zoomFactor; }

  int contentWidth() const {
    if (!isOpened())
      return 0;
    poppler::page *page = doc->create_page(currentPage);
    if (page == nullptr)
      return 0;
    poppler::rectf rect = page->page_rect();
    delete page;
    return std::max(1, (int)std::lround(rect.width() * effectiveZoom()));
  }

  int contentHeight() const {
    if (!isOpened())
      return 0;
    poppler::page *page = doc->create_page(currentPage);
    if (page == nullptr)
      return 0;
    poppler::rectf rect = page->page_rect();
    delete page;
    return std::max(1, (int)std::lround(rect.height() * effectiveZoom()));
  }

  void clampScroll() {
    const int maxX = std::max(0, contentWidth() - viewWidth);
    const int maxY = std::max(0, contentHeight() - viewHeight);
    if (scrollX < 0)
      scrollX = 0;
    if (scrollY < 0)
      scrollY = 0;
    if (scrollX > maxX)
      scrollX = maxX;
    if (scrollY > maxY)
      scrollY = maxY;
  }

  void recalcBaseZoom() {
    if (!isOpened() || viewWidth <= 0)
      return;
    poppler::page *page = doc->create_page(currentPage);
    if (page == nullptr)
      return;
    poppler::rectf rect = page->page_rect();
    delete page;
    const double pageWidthPt = rect.width();
    if (pageWidthPt <= 0.0)
      return;
    baseZoom = (float)((double)viewWidth / pageWidthPt);
    if (baseZoom < 0.05f)
      baseZoom = 0.05f;
  }

  bool scrollBy(int dx, int dy) {
    const int oldX = scrollX;
    const int oldY = scrollY;
    scrollX += dx;
    scrollY += dy;
    clampScroll();
    return oldX != scrollX || oldY != scrollY;
  }
};

LVPdfView::LVPdfView() { m_impl = new Impl(); }

void LVPdfView::SetFontDir(const lString32 &dir) {
  GlobalParams::setFontDir(UnicodeToUtf8(dir).c_str());
}

LVPdfView::~LVPdfView() { delete m_impl; }

bool LVPdfView::LoadDocument(const lString32 &path) {
  Close();
  const std::string pathUtf8 = UnicodeToUtf8(path).c_str();
  m_impl->doc = poppler::document::load_from_file(pathUtf8);
  return FinishLoading(path, LVOpenFileStream(path.c_str(), LVOM_READ));
}

bool LVPdfView::LoadDocument(LVStreamRef stream, const lString32 &name) {
  Close();
  if (stream.isNull())
    return false;
  const lvsize_t size = stream->GetSize();
  if (size == 0 || size > (lvsize_t)std::numeric_limits<int>::max())
    return false;
  m_impl->data.resize(size);
  lvsize_t bytesRead = 0;
  stream->SetPos(0);
  if (stream->Read(m_impl->data.data(), size, &bytesRead) != LVERR_OK ||
      bytesRead != size) {
    CRLog::error("LVPdfView::LoadDocument(): failed to read '%s'",
                 LCSTR(name));
    Close();
    return false;
  }
  m_impl->doc = poppler::document::load_from_raw_data(m_impl->data.data(),
                                                      (int)size);
  return FinishLoading(name, stream);
}

bool LVPdfView::FinishLoading(const lString32 &path, LVStreamRef stream) {
  if (m_impl->doc == nullptr) {
    CRLog::error("LVPdfView::LoadDocument(): failed to open '%s'", LCSTR(path));
    Close();
    return false;
  }

  m_impl->pageCount = m_impl->doc->pages();
  if (m_impl->pageCount <= 0) {
    CRLog::error("LVPdfView::LoadDocument(): no pages in '%s'", LCSTR(path));
    Close();
    return false;
  }

  m_impl->currentPage = 0;
  m_impl->zoomFactor = 1.0f;
  m_impl->scrollX = 0;
  m_impl->scrollY = 0;
  m_impl->filePath = path;
  if (!stream.isNull()) {
    m_impl->fileSize = stream->GetSize();
    const lString8 hash = stream->getsha256();
    if (!hash.empty())
      m_impl->fileHash = Utf8ToUnicode(cs8("sha256:") + hash);
  }
  m_impl->recalcBaseZoom();
  m_impl->clampScroll();

  CRLog::info("LVPdfView::LoadDocument(): loaded '%s', pages=%d", LCSTR(path),
              m_impl->pageCount);
  return true;
}

void LVPdfView::Close() {
  if (m_impl->doc != nullptr) {
    delete m_impl->doc;
    m_impl->doc = nullptr;
  }
  m_impl->pageCount = 0;
  m_impl->currentPage = 0;
  m_impl->scrollX = 0;
  m_impl->scrollY = 0;
  m_impl->filePath.clear();
  m_impl->fileSize = 0;
  m_impl->fileHash.clear();
  m_impl->data = std::vector<char>();
}

int LVPdfView::GetWidth() const { return m_impl->viewWidth; }

int LVPdfView::GetHeight() const { return m_impl->viewHeight; }

int LVPdfView::GetScrollX() const { return m_impl->scrollX; }

int LVPdfView::GetScrollY() const { return m_impl->scrollY; }

lUInt64 LVPdfView::GetFileSize() const { return m_impl->fileSize; }

lString32 LVPdfView::GetFileHash() const { return m_impl->fileHash; }

void LVPdfView::Resize(int width, int height) {
  m_impl->viewWidth = std::max(0, width);
  m_impl->viewHeight = std::max(0, height);
  if (!m_impl->isOpened())
    return;
  m_impl->recalcBaseZoom();
  m_impl->clampScroll();
}

void LVPdfView::Draw(LVDrawBuf &drawBuf, bool invertColors) {
  drawBuf.Clear(invertColors ? 0x00000000 : 0x00FFFFFF);

  if (!m_impl->isOpened() || drawBuf.GetBitsPerPixel() != 32)
    return;

  poppler::page *page = m_impl->doc->create_page(m_impl->currentPage);
  if (page == nullptr)
    return;

  const double dpi = 72.0 * m_impl->effectiveZoom();
  poppler::image img = m_impl->renderer.render_page(page, dpi, dpi);
  delete page;

  if (!img.is_valid() || img.format() != poppler::image::format_argb32) {
    CRLog::warn("LVPdfView::Draw(): render_page() failed or returned "
                "unsupported format");
    return;
  }

  const int dstW = drawBuf.GetWidth();
  const int dstH = drawBuf.GetHeight();
  const int srcW = img.width();
  const int srcH = img.height();
  const int srcRowBytes = img.bytes_per_row();

  const int srcX0 = m_impl->scrollX;
  const int srcY0 = m_impl->scrollY;
  const int copyW = std::max(0, std::min(dstW, srcW - srcX0));
  const int copyH = std::max(0, std::min(dstH, srcH - srcY0));
  if (copyW <= 0 || copyH <= 0)
    return;

  const lUInt8 *srcData = (const lUInt8 *)img.const_data();
  for (int y = 0; y < copyH; ++y) {
    const lUInt8 *srcRow = srcData + (srcY0 + y) * srcRowBytes + srcX0 * 4;
    lUInt32 *dstRow = (lUInt32 *)drawBuf.GetScanLine(y);
    for (int x = 0; x < copyW; ++x) {
      // poppler::image::format_argb32 is 0xAARRGGBB in uint32 value.
      // crengine 32bpp internal color is 0x00RRGGBB; alpha is applied later.
      const lUInt32 popplerArgb = ((const lUInt32 *)srcRow)[x];
      lUInt32 color = popplerArgb & 0x00FFFFFFu;
      if (invertColors) {
        color = (~color) & 0x00FFFFFFu;
      }
      dstRow[x] = color;
    }
  }
}

bool LVPdfView::DrawPageThumbnail(LVDrawBuf &drawBuf, int pageIndex,
                                  bool invertColors) {
  drawBuf.Clear(invertColors ? 0x00000000 : 0x00FFFFFF);
  if (!m_impl->isOpened() || drawBuf.GetBitsPerPixel() != 32)
    return false;

  if (pageIndex < 0)
    pageIndex = 0;
  if (pageIndex >= m_impl->pageCount)
    pageIndex = m_impl->pageCount - 1;

  poppler::page *page = m_impl->doc->create_page(pageIndex);
  if (page == nullptr)
    return false;

  const int dstW = drawBuf.GetWidth();
  const int dstH = drawBuf.GetHeight();
  poppler::rectf rect = page->page_rect();
  const double pageW = rect.width();
  const double pageH = rect.height();
  if (dstW <= 0 || dstH <= 0 || pageW <= 0.0 || pageH <= 0.0) {
    delete page;
    return false;
  }

  const double sx = (double)dstW / pageW;
  const double sy = (double)dstH / pageH;
  const double scale = std::min(sx, sy);
  if (scale <= 0.0) {
    delete page;
    return false;
  }
  const double dpi = 72.0 * scale;

  poppler::image img = m_impl->renderer.render_page(page, dpi, dpi);
  delete page;
  if (!img.is_valid() || img.format() != poppler::image::format_argb32)
    return false;

  const int srcW = img.width();
  const int srcH = img.height();
  const int srcRowBytes = img.bytes_per_row();
  const int copyW = std::max(0, std::min(dstW, srcW));
  const int copyH = std::max(0, std::min(dstH, srcH));
  if (copyW <= 0 || copyH <= 0)
    return false;

  const int dstX0 = std::max(0, (dstW - copyW) / 2);
  const int dstY0 = std::max(0, (dstH - copyH) / 2);
  const lUInt8 *srcData = (const lUInt8 *)img.const_data();
  for (int y = 0; y < copyH; ++y) {
    const lUInt8 *srcRow = srcData + y * srcRowBytes;
    lUInt32 *dstRow = (lUInt32 *)drawBuf.GetScanLine(dstY0 + y);
    dstRow += dstX0;
    for (int x = 0; x < copyW; ++x) {
      const lUInt32 popplerArgb = ((const lUInt32 *)srcRow)[x];
      lUInt32 color = popplerArgb & 0x00FFFFFFu;
      if (invertColors)
        color = (~color) & 0x00FFFFFFu;
      dstRow[x] = color;
    }
  }
  return true;
}

bool LVPdfView::ProcessCommand(int cmd, int param) {
  if (!m_impl->isOpened())
    return false;

  if (cmd == DCMD_CLOSE_BOOK) {
    Close();
    return true;
  }

  switch (cmd) {
  case DCMD_BEGIN:
    if (m_impl->currentPage != 0 || m_impl->scrollX != 0 ||
        m_impl->scrollY != 0) {
      m_impl->currentPage = 0;
      m_impl->scrollX = 0;
      m_impl->scrollY = 0;
      m_impl->recalcBaseZoom();
      return true;
    }
    return false;

  case DCMD_END:
    if (m_impl->currentPage != m_impl->pageCount - 1) {
      m_impl->currentPage = m_impl->pageCount - 1;
      m_impl->scrollX = 0;
      m_impl->scrollY = 0;
      m_impl->recalcBaseZoom();
      m_impl->clampScroll();
      return true;
    }
    return false;

  case DCMD_GO_POS:
  case DCMD_GO_PAGE: {
    if (m_impl->pageCount <= 0)
      return false;
    int pageNo = std::max(0, std::min(param, m_impl->pageCount - 1));
    if (pageNo != m_impl->currentPage) {
      m_impl->currentPage = pageNo;
      m_impl->scrollX = 0;
      m_impl->scrollY = 0;
      m_impl->recalcBaseZoom();
      return true;
    }
    return false;
  }

  case DCMD_ZOOM_IN: {
    const float oldZoom = m_impl->zoomFactor;
    m_impl->zoomFactor = std::min(8.0f, m_impl->zoomFactor * 1.25f);
    if (m_impl->zoomFactor != oldZoom) {
      m_impl->clampScroll();
      return true;
    }
    return false;
  }

  case DCMD_ZOOM_OUT: {
    const float oldZoom = m_impl->zoomFactor;
    m_impl->zoomFactor = std::max(0.25f, m_impl->zoomFactor / 1.25f);
    if (m_impl->zoomFactor != oldZoom) {
      m_impl->clampScroll();
      return true;
    }
    return false;
  }

  case DCMD_LINEUP:
    return m_impl->scrollBy(0, -std::max(16, m_impl->viewHeight / 12));

  case DCMD_LINEDOWN:
    return m_impl->scrollBy(0, std::max(16, m_impl->viewHeight / 12));

  case DCMD_SCROLL_BY:
    return m_impl->scrollBy(0, param);

  case DCMD_PAGEDOWN:
    if (m_impl->scrollBy(0, std::max(1, m_impl->viewHeight - 32)))
      return true;
    if (m_impl->currentPage + 1 < m_impl->pageCount) {
      ++m_impl->currentPage;
      m_impl->scrollX = 0;
      m_impl->scrollY = 0;
      m_impl->recalcBaseZoom();
      return true;
    }
    return false;

  case DCMD_PAGEUP:
    if (m_impl->scrollBy(0, -std::max(1, m_impl->viewHeight - 32)))
      return true;
    if (m_impl->currentPage > 0) {
      --m_impl->currentPage;
      m_impl->scrollX = 0;
      m_impl->scrollY =
          std::max(0, m_impl->contentHeight() - m_impl->viewHeight);
      m_impl->recalcBaseZoom();
      m_impl->clampScroll();
      return true;
    }
    return false;

  case DCMD_REQUEST_RENDER:
    return true;

  default:
    break;
  }

  return false;
}

bool LVPdfView::IsDocumentOpened() const { return m_impl->isOpened(); }

int LVPdfView::GetPageCount() const { return m_impl->pageCount; }

int LVPdfView::GetCurrentPage() const { return m_impl->currentPage; }

lString32 LVPdfView::GetFilePath() const { return m_impl->filePath; }
