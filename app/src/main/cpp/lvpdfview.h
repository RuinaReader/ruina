/***************************************************************************
 *   book reader based on crengine-ng                                      *
 *   Copyright (C) 2026 by the lxreader contributors                       *
 *                                                                         *
 *   This program is free software: you can redistribute it and/or modify  *
 *   it under the terms of the GNU General Public License as published by  *
 *   the Free Software Foundation, either version 3 of the License, or     *
 *   (at your option) any later version.                                   *
 ***************************************************************************/

#ifndef LVPDFVIEW_H
#define LVPDFVIEW_H

#include <lvdrawbuf.h>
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
   * Open a PDF file from the file-system.
   * Returns true on success.
   */
  bool LoadDocument(const lString32 &path);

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
  lString32 GetFilePath() const;

private:
  struct Impl;
  Impl *m_impl;

  // Non-copyable
  LVPdfView(const LVPdfView &) = delete;
  LVPdfView &operator=(const LVPdfView &) = delete;
};

#endif // LVPDFVIEW_H
