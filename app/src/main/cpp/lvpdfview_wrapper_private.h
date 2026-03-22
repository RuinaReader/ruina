/***************************************************************************
 *   book reader based on crengine-ng                                      *
 *   Copyright (C) 2026 by the lxreader contributors                       *
 *                                                                         *
 *   This program is free software: you can redistribute it and/or modify  *
 *   it under the terms of the GNU General Public License as published by  *
 *   the Free Software Foundation, either version 3 of the License, or     *
 *   (at your option) any later version.                                   *
 ***************************************************************************/

#ifndef LVPDFVIEW_WRAPPER_PRIVATE_H
#define LVPDFVIEW_WRAPPER_PRIVATE_H

#ifdef CR_HAS_POPPLER
#include "lvpdfview.h"

class LVPdfViewWrapperPrivate {
public:
  LVPdfViewWrapperPrivate();
  ~LVPdfViewWrapperPrivate();

  bool loadDocument(const lString32 &fileName);
  void resize(int width, int height);
  void draw(LVDrawBuf &drawBuf, bool invertColors = false);
  bool processCommand(int command, int param);

  bool isDocumentOpened() const;
  int getPageCount() const;
  int getCurrentPage() const;
  lString32 getFilePath() const;

  void close();

private:
  LVPdfView *m_view;
};
#endif // CR_HAS_POPPLER

#endif // LVPDFVIEW_WRAPPER_PRIVATE_H
