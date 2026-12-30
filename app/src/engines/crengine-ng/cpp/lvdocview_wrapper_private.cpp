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

#include "lvdocview_wrapper_private.h"
#include "lvdocviewcmd_extra.h"

#include <ldomdocument.h>
#include <lvfntman.h>
#include <lvrend.h>

LVDocViewWrapperPrivate::LVDocViewWrapperPrivate() {
  m_doc = new LVDocView(32, false);
#ifdef CR_HAS_POPPLER
  pdfView = nullptr;
#endif
  m_doc->setMinFontSize(8);
  m_doc->setMaxFontSize(320);
  m_doc->Resize(360, 640);
  m_forcedScrollViewMode = false;
  m_pendingViewMode = DVM_PAGES; // doesn't affect anything here
}

LVDocViewWrapperPrivate::~LVDocViewWrapperPrivate() {
  closeBook();
  delete m_doc;
  // The fonts it has used are only free now. Twice, because some of them hold others for the letters they don't have
  fontMan->gc();
  fontMan->gc();
}

lString32 LVDocViewWrapperPrivate::getLink(int x, int y) {
  ldomXPointer p = m_doc->getNodeByPoint(lvPoint(x, y));
  if (!p.isNull())
    return p.getHRef();
  return lString32::empty_str;
}

lString32 LVDocViewWrapperPrivate::getLink(int x, int y, int r) {
  const int step = 5;
  int n = r / step;
  r = n * step;
  if (r == 0)
    return getLink(x, y);
  lString32 link;
  for (int xx = -r; xx <= r; xx += step) {
    link = getLink(x + xx, y - r);
    if (!link.empty())
      return link;
    link = getLink(x + xx, y + r);
    if (!link.empty())
      return link;
  }
  for (int yy = -r + step; yy <= r - step; yy += step) {
    link = getLink(x + r, y + yy);
    if (!link.empty())
      return link;
    link = getLink(x - r, y + yy);
    if (!link.empty())
      return link;
  }
  return lString32::empty_str;
}

bool LVDocViewWrapperPrivate::closePdf() {
#ifdef CR_HAS_POPPLER
  if (pdfView != nullptr) {
    pdfView->close();
    delete pdfView;
    pdfView = nullptr;
    return true;
  }
#endif
  return false;
}

bool LVDocViewWrapperPrivate::closeBook() {
  bool closed = closePdf();
  if (m_doc->isDocumentOpened()) {
    m_doc->savePosition();
    m_doc->getDocument()->updateMap();
    // saveHistory(lString32::empty_str);
    m_doc->close();
    closed = true;
  }
  return closed;
}

int LVDocViewWrapperPrivate::processCommand(int command, int param) {
  if (command == DCMD_CLOSE_BOOK)
    return closeBook();

  switch (command) {
  case DCMD_PAGEUP:
    if (m_doc->getViewMode() == DVM_SCROLL) {
      int offset = -m_doc->GetHeight() + m_doc->getAvgTextLineHeight();
      return m_doc->doCommand(DCMD_SCROLL_BY, offset);
    }
    return m_doc->doCommand((LVDocCmd)command, param);
  case DCMD_PAGEDOWN:
    if (m_doc->getViewMode() == DVM_SCROLL) {
      int offset = m_doc->GetHeight() - m_doc->getAvgTextLineHeight();
      return m_doc->doCommand(DCMD_SCROLL_BY, offset);
    }
    return m_doc->doCommand((LVDocCmd)command, param);
  default:
    return m_doc->doCommand((LVDocCmd)command, param);
  }
}

ContinuousOperationResult LVDocViewWrapperPrivate::updateCache(long timeout) {
  CRTimerUtil timer(timeout);
  // TODO: use mutex to lock critical section
  m_timeoutControl = timer;
  return m_doc->updateCache(m_timeoutControl);
}

void LVDocViewWrapperPrivate::cancelLongCachingOperation() {
  // TODO: use mutex to lock critical section since this function called from
  // another thread
  m_timeoutControl.cancel();
}

bool LVDocViewWrapperPrivate::setForceScrollViewMode(bool value) {
  if (m_forcedScrollViewMode == value)
    return false;
  bool res = false;
  if (value) {
    if (DVM_SCROLL != m_doc->getViewMode()) {
      m_pendingViewMode = DVM_PAGES;
      m_doc->setViewMode(DVM_SCROLL);
      res = true;
    } else {
      m_pendingViewMode = DVM_SCROLL;
    }
  } else {
    if (m_pendingViewMode != m_doc->getViewMode()) {
      m_doc->setViewMode(m_pendingViewMode);
      res = true;
    }
  }
  m_forcedScrollViewMode = value;
  return res;
}
