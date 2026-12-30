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

#include "bookinput.h"

#include <cerrno>
#include <fcntl.h>
#include <sys/stat.h>
#include <unistd.h>

#include <crlog.h>
#include <lvstreamutils.h>

namespace {

/// Reads a file that is open already. Android hands over files of other apps like that, without a path.
class DescriptorStream : public LVStream {
  int m_fd;
  lvsize_t m_size;
  lvpos_t m_pos = 0;
  lString8 m_hash;
  lUInt32 m_crc = 0;
  bool m_hasCrc = false;

public:
  DescriptorStream(int fd, lvsize_t size) : m_fd(fd), m_size(size) {}

  ~DescriptorStream() override { close(m_fd); }

  lverror_t Seek(lvoffset_t offset, lvseek_origin_t origin,
                 lvpos_t *pNewPos) override {
    lInt64 pos = offset;
    if (origin == LVSEEK_CUR)
      pos += (lInt64)m_pos;
    else if (origin == LVSEEK_END)
      pos += (lInt64)m_size;
    if (pos < 0 || pos > (lInt64)m_size)
      return LVERR_FAIL;
    m_pos = (lvpos_t)pos;
    if (pNewPos != nullptr)
      *pNewPos = m_pos;
    return LVERR_OK;
  }

  // The place in the file is shared with whoever has given the descriptor, so it is neither used nor changed
  lverror_t Read(void *buf, lvsize_t count, lvsize_t *nBytesRead) override {
    lvsize_t done = 0;
    while (done < count && m_pos < m_size) {
      ssize_t res = pread64(m_fd, (char *)buf + done, count - done, m_pos);
      if (res < 0 && errno == EINTR)
        continue;
      if (res <= 0)
        break;
      done += res;
      m_pos += res;
    }
    if (nBytesRead != nullptr)
      *nBytesRead = done;
    // As the other streams: it's no error to be at the end
    return done > 0 || count == 0 || m_pos >= m_size ? LVERR_OK : LVERR_FAIL;
  }

  lverror_t GetSize(lvsize_t *pSize) override {
    *pSize = m_size;
    return LVERR_OK;
  }

  lvsize_t GetSize() override { return m_size; }

  bool Eof() override { return m_pos >= m_size; }

  lverror_t SetSize(lvsize_t) override { return LVERR_NOTIMPL; }

  lverror_t Write(const void *, lvsize_t, lvsize_t *) override {
    return LVERR_NOTIMPL;
  }

  lverror_t getsha256(lString8 &dst) override {
    if (m_hash.empty()) {
      lverror_t res = LVStream::getsha256(m_hash);
      if (res != LVERR_OK)
        return res;
    }
    dst = m_hash;
    return LVERR_OK;
  }

  void setKnownSha256(const lString8 &hash) override { m_hash = hash; }

  // The engine asks for it more than once
  lverror_t getcrc32(lUInt32 &dst) override {
    if (!m_hasCrc) {
      lverror_t res = LVStream::getcrc32(m_crc);
      if (res != LVERR_OK)
        return res;
      m_hasCrc = true;
    }
    dst = m_crc;
    return LVERR_OK;
  }
};

LVStreamRef openDescriptor(int descriptor) {
  struct stat64 info = {};
  // What can only be read from start to end, such as a pipe, is nothing for the engine
  if (fstat64(descriptor, &info) != 0 || !S_ISREG(info.st_mode)) {
    CRLog::error("descriptor %d is no file", descriptor);
    return LVStreamRef();
  }
  const int own = fcntl(descriptor, F_DUPFD_CLOEXEC, 0);
  if (own < 0) {
    CRLog::error("can't duplicate descriptor %d: %d", descriptor, errno);
    return LVStreamRef();
  }
  return LVStreamRef(new DescriptorStream(own, (lvsize_t)info.st_size));
}

} // namespace

LVStreamRef openBookInput(CRJNIEnv &env, jstring path, jbyteArray bytes,
                          jint descriptor, jstring fingerprint) {
  LVStreamRef stream =
      bytes != nullptr ? env.jbyteArrayToStream(bytes)
      : path != nullptr
          ? LVOpenFileStream(env.fromJavaString(path).c_str(), LVOM_READ)
          : openDescriptor(descriptor);
  if (fingerprint != nullptr && !stream.isNull()) {
    const lString8 known = UnicodeToUtf8(env.fromJavaString(fingerprint));
    if (known.startsWith("sha256:"))
      stream->setKnownSha256(known.substr(7));
  }
  return stream;
}
