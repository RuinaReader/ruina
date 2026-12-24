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

#ifndef LVPDFVIEW_WRAPPER_PRIVATE_H
#define LVPDFVIEW_WRAPPER_PRIVATE_H

#ifdef CR_HAS_POPPLER
#include "lvpdfview.h"

class LVPdfViewWrapperPrivate {
public:
  LVPdfViewWrapperPrivate();
  ~LVPdfViewWrapperPrivate();

  bool loadDocument(const lString32 &fileName);
  bool loadDocument(LVStreamRef stream, const lString32 &name);
  void resize(int width, int height);
  void draw(LVDrawBuf &drawBuf, bool invertColors = false);
  bool processCommand(int command, int param);

  bool isDocumentOpened() const;
  int getPageCount() const;
  int getCurrentPage() const;
  int getWidth() const;
  int getHeight() const;
  int getScrollX() const;
  int getScrollY() const;
  lString32 getFilePath() const;
  lUInt64 getFileSize() const;
  lString32 getFileHash() const;

  void close();

private:
  LVPdfView *m_view;
};
#endif // CR_HAS_POPPLER

#endif // LVPDFVIEW_WRAPPER_PRIVATE_H
