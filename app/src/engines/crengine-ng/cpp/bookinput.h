/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

#ifndef BOOKINPUT_H
#define BOOKINPUT_H

#include <lvstream.h>

#include "crjnienv.h"

/**
 * The file of a book, given by its path, by its bytes, or as a file that is open already.
 * One of the first two isn't null, or the descriptor isn't negative. The descriptor is duplicated, so the caller can
 * close its own.
 *
 * @param fingerprint "sha256:…" of the whole file if the app knows it, else null
 */
LVStreamRef openBookInput(CRJNIEnv &env, jstring path, jbyteArray bytes, jint descriptor, jstring fingerprint = nullptr);

#endif // BOOKINPUT_H
