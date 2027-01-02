/***************************************************************************
 *   crengine-ng                                                           *
 *   Copyright (C) 2026 Ruina Contributors                                 *
 *                                                                         *
 *   This program is free software; you can redistribute it and/or         *
 *   modify it under the terms of the GNU General Public License           *
 *   as published by the Free Software Foundation; either version 2        *
 *   of the License, or (at your option) any later version.                *
 *                                                                         *
 *   This program is distributed in the hope that it will be useful,       *
 *   but WITHOUT ANY WARRANTY; without even the implied warranty of        *
 *   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the         *
 *   GNU General Public License for more details.                          *
 *                                                                         *
 *   You should have received a copy of the GNU General Public License     *
 *   along with this program; if not, write to the Free Software           *
 *   Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston,            *
 *   MA 02110-1301, USA.                                                   *
 ***************************************************************************/

#include "lvfontthreads.h"

#include <crlocks.h>
#include <mutex>

namespace
{
/// Fonts call themselves and each other, so the same thread can lock it again
class FontMutex: public CRMutex
{
    std::recursive_mutex m_mutex;
public:
    virtual void acquire() {
        m_mutex.lock();
    }
    virtual void release() {
        m_mutex.unlock();
    }
};

struct ThreadState {
    bool isOther;
    bool hasGivenUp;
};
} // namespace

static thread_local ThreadState t_state = { false, false };

bool LVFontThreads::s_isActive = false;

// The mutex that was there before, if the program has set any
static CRMutex* s_usualMutex = NULL;

void LVFontThreads::begin() {
    static FontMutex mutex;
    s_usualMutex = _fontMutex;
    if (!_fontMutex)
        _fontMutex = &mutex;
    s_isActive = true;
}

void LVFontThreads::end() {
    s_isActive = false;
    _fontMutex = s_usualMutex;
}

void LVFontThreads::enter() {
    t_state.isOther = true;
}

bool LVFontThreads::isOther() {
    return s_isActive && t_state.isOther;
}

void LVFontThreads::giveUp() {
    t_state.hasGivenUp = true;
}

bool LVFontThreads::hasGivenUp() {
    return s_isActive && t_state.hasGivenUp;
}

bool LVFontThreads::takeGivenUp() {
    const bool res = t_state.hasGivenUp;
    t_state.hasGivenUp = false;
    return res;
}
