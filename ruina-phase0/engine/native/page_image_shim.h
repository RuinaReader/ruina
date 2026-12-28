// For the unit tests in the 'app' variant, which has no page image cache: draws the page into a buffer of its own, as the app does.
#pragma once
#include <lvdocview.h>
#include <lvcolordrawbuf.h>
struct Phase0PageImage {
    LVDrawBufRef buf;
    LVDrawBuf* getDrawBuf() { return buf.get(); }
    LVDrawBufRef getDrawBufRef() { return buf; }
};
struct LVDocImageRef {
    Phase0PageImage image;
    bool isNull() const { return image.buf.isNull(); }
    Phase0PageImage* operator->() { return &image; }
};
inline LVDocImageRef phase0PageImage(LVDocView& v) {
    LVDocImageRef r;
    r.image.buf = LVDrawBufRef(new LVColorDrawBuf(v.GetWidth(), v.GetHeight(), 32));
    v.checkRender();
    v.Draw(*r.image.buf, true);
    return r;
}
inline LVDocImageRef phase0PageImage(LVDocView* v) { return phase0PageImage(*v); }
