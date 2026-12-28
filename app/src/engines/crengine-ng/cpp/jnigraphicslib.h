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

#ifndef JNIGRAPHICSLIB_H
#define JNIGRAPHICSLIB_H

#include <stdint.h>

#include <jni.h>

class LVDrawBuf;

/// Access to the memory of the pictures of the app, which are different objects on each platform
class BitmapAccessorInterface {
public:
    /// target is the PixelTarget, jbitmap its platformObject. Null if it can't be drawn into.
    virtual LVDrawBuf *lock(JNIEnv *env, jobject target, jobject jbitmap) = 0;

    virtual void unlock(JNIEnv *env, jobject jbitmap, LVDrawBuf *buf) = 0;

    static BitmapAccessorInterface *getInstance();

    virtual ~BitmapAccessorInterface() {}
};

/// A picture of the app (PixelTarget in Kotlin), ready to be drawn into for as long as this object lives.
class PixelTargetLock {
public:
    /// target may be null, then buf() is null too
    PixelTargetLock(JNIEnv *env, jobject target);

    ~PixelTargetLock();

    LVDrawBuf *buf() { return m_buf; }

    /// Asks a PixelAllocator for a picture. Returns null if it has no memory.
    static jobject allocate(JNIEnv *env, jobject allocator, int width, int height);

private:
    PixelTargetLock(const PixelTargetLock &) = delete;

    PixelTargetLock &operator=(const PixelTargetLock &) = delete;

    JNIEnv *m_env;
    jobject m_platformObject;
    LVDrawBuf *m_buf;
};

#endif // JNIGRAPHICSLIB_H
