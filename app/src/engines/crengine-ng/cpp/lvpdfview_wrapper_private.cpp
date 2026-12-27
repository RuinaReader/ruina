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

#include "lvpdfview_wrapper_private.h"

LVPdfViewWrapperPrivate::LVPdfViewWrapperPrivate() { m_view = new LVPdfView(); }

LVPdfViewWrapperPrivate::~LVPdfViewWrapperPrivate() { delete m_view; }

bool LVPdfViewWrapperPrivate::loadDocument(const lString32 &fileName) {
  return m_view->LoadDocument(fileName);
}

bool LVPdfViewWrapperPrivate::loadDocument(LVStreamRef stream,
                                           const lString32 &name) {
  return m_view->LoadDocument(stream, name);
}

void LVPdfViewWrapperPrivate::resize(int width, int height) {
  m_view->Resize(width, height);
}

void LVPdfViewWrapperPrivate::draw(LVDrawBuf &drawBuf, bool invertColors) {
  m_view->Draw(drawBuf, invertColors);
}

bool LVPdfViewWrapperPrivate::processCommand(int command, int param) {
  return m_view->ProcessCommand(command, param);
}

bool LVPdfViewWrapperPrivate::isDocumentOpened() const {
  return m_view->IsDocumentOpened();
}

int LVPdfViewWrapperPrivate::getPageCount() const {
  return m_view->GetPageCount();
}

int LVPdfViewWrapperPrivate::getCurrentPage() const {
  return m_view->GetCurrentPage();
}

int LVPdfViewWrapperPrivate::getWidth() const { return m_view->GetWidth(); }

int LVPdfViewWrapperPrivate::getHeight() const { return m_view->GetHeight(); }

int LVPdfViewWrapperPrivate::getScrollX() const { return m_view->GetScrollX(); }

int LVPdfViewWrapperPrivate::getScrollY() const { return m_view->GetScrollY(); }

lString32 LVPdfViewWrapperPrivate::getFilePath() const {
  return m_view->GetFilePath();
}

lUInt64 LVPdfViewWrapperPrivate::getFileSize() const {
  return m_view->GetFileSize();
}

lString32 LVPdfViewWrapperPrivate::getFileHash() const {
  return m_view->GetFileHash();
}

void LVPdfViewWrapperPrivate::close() { m_view->Close(); }
