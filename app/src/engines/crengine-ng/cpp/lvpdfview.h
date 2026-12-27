/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 * Modified by YAReader Contributors.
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

#ifndef LVPDFVIEW_H
#define LVPDFVIEW_H

#include <lvdrawbuf.h>
#include <lvstream.h>
#include <lvstring.h>

/**
 * Fixed-layout PDF viewer backed by the Poppler C++ library.
 *
 * Lifecycle:
 *   1. Construct with default constructor.
 *   2. Call Resize() to provide the viewport dimensions.
 *   3. Call LoadDocument() to open a file.
 *   4. Call Draw() to render the current page into any LVDrawBuf.
 *   5. Call ProcessCommand() to handle navigation / zoom commands.
 */
class LVPdfView {
public:
  LVPdfView();
  ~LVPdfView();

  /**
   * Set the folder with the 14 standard fonts, for text in fonts that are not in
   * the PDF file. Without them such text is not drawn at all.
   * Only has an effect on documents that are opened while no other one is open.
   */
  static void SetFontDir(const lString32 &dir);

  /**
   * Open a PDF file from the file-system.
   * Returns true on success.
   */
  bool LoadDocument(const lString32 &path);

  /**
   * Open a PDF document from a stream. The data is copied.
   * @param name name of the stream, returned by GetFilePath()
   * Returns true on success.
   */
  bool LoadDocument(LVStreamRef stream, const lString32 &name);

  /** Close the current document and free all resources. */
  void Close();

  /** Update the viewport dimensions (pixels). Triggers a zoom recalculation. */
  void Resize(int width, int height);

  /**
   * Render the current page into drawBuf.
   * The buffer is filled with a white background first; the PDF page is
   * rendered on top at the current zoom and scroll position.
   *
   * Pixels are written in crengine's internal BGRX 32-bit format so that
   * LVColorDrawBufEx::convert() produces the correct Android RGBA_8888 output.
   */
  void Draw(LVDrawBuf &drawBuf, bool invertColors = false);

  /**
   * Render a page thumbnail fit-into drawBuf for use as a document cover.
   * Returns true when a page image is rendered into drawBuf.
   */
  bool DrawPageThumbnail(LVDrawBuf &drawBuf, int pageIndex = 0,
                         bool invertColors = false);

  /**
   * Handle a DCMD_* navigation command.
   * Supported: DCMD_BEGIN(100), DCMD_END(110),
   *            DCMD_PAGEUP(102), DCMD_PAGEDOWN(103),
   *            DCMD_LINEUP(101), DCMD_LINEDOWN(104),
   *            DCMD_SCROLL_BY(127),
   *            DCMD_GO_PAGE(112),
   *            DCMD_ZOOM_IN(113), DCMD_ZOOM_OUT(114).
   * Returns true if the command was consumed and a redraw is necessary.
   */
  bool ProcessCommand(int cmd, int param);

  bool IsDocumentOpened() const;
  int GetPageCount() const;
  int GetCurrentPage() const; ///< 0-based
  int GetWidth() const;       ///< viewport width, pixels
  int GetHeight() const;      ///< viewport height, pixels
  int GetScrollX() const;     ///< offset inside the current page, pixels
  int GetScrollY() const;     ///< offset inside the current page, pixels
  lString32 GetFilePath() const;
  lUInt64 GetFileSize() const;
  /// Hash of the file in the same form as LVDocView::getFileHash()
  lString32 GetFileHash() const;

private:
  bool FinishLoading(const lString32 &path, LVStreamRef stream);

  struct Impl;
  Impl *m_impl;

  // Non-copyable
  LVPdfView(const LVPdfView &) = delete;
  LVPdfView &operator=(const LVPdfView &) = delete;
};

#endif // LVPDFVIEW_H
