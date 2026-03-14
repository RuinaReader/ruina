/***************************************************************************
 *   book reader based on crengine-ng                                      *
 *   Copyright (C) 2026 by the lxreader contributors                       *
 *                                                                         *
 *   This program is free software: you can redistribute it and/or modify  *
 *   it under the terms of the GNU General Public License as published by  *
 *   the Free Software Foundation, either version 3 of the License, or     *
 *   (at your option) any later version.                                   *
 ***************************************************************************/

#include "lvpdfview_wrapper_private.h"

LVPdfViewWrapperPrivate::LVPdfViewWrapperPrivate() { m_view = new LVPdfView(); }

LVPdfViewWrapperPrivate::~LVPdfViewWrapperPrivate() { delete m_view; }

bool LVPdfViewWrapperPrivate::loadDocument(const lString32 &fileName) {
  return m_view->LoadDocument(fileName);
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

lString32 LVPdfViewWrapperPrivate::getFilePath() const {
  return m_view->GetFilePath();
}

void LVPdfViewWrapperPrivate::close() { m_view->Close(); }
