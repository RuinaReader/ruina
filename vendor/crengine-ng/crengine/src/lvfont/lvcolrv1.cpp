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


#include "lvcolrv1.h"

#if (USE_FREETYPE == 1) && (USE_HARFBUZZ == 1)

// Older versions can't describe such a glyph
#if ((FREETYPE_MAJOR * 10000 + FREETYPE_MINOR * 100 + FREETYPE_PATCH) >= 21300) && HB_VERSION_ATLEAST(11, 2, 0)
#define DRAW_COLRV1 1
#else
#define DRAW_COLRV1 0
#endif

#if DRAW_COLRV1 == 1

#include FT_COLOR_H
#include FT_OUTLINE_H

#include <algorithm>
#include <math.h>
#include <stdlib.h>
#include <string.h>

// HarfBuzz walks through the description of the glyph (it limits the depth and notices loops) and calls the functions
// of ColrV1Painter: "from now on only inside of this outline", "fill with this gradient", and so on.
//
// Pixels have their y axis upwards here, as fonts have it; the first row of a bitmap is the one at the top.

namespace
{

// Larger glyphs are left out. One pixel is 4 bytes, and there can be several layers.
const int MAX_GLYPH_SIDE = 2048;
const size_t MAX_MEMORY = 64 * 1024 * 1024;
// How much can be open at the same time. HarfBuzz stops at a depth of 64, one step opens at most 3 transforms and 2 clips.
const int MAX_TRANSFORMS = 256;
const int MAX_CLIPS = 256;
const int MAX_LAYERS = 160;

inline lUInt32 div255(lUInt32 n) {
    n += 128;
    return (n + (n >> 8)) >> 8;
}

struct PixelRect
{
    int left, bottom, right, top;

    bool isEmpty() const {
        return left >= right || bottom >= top;
    }
    int width() const {
        return right - left;
    }
    int height() const {
        return top - bottom;
    }
    size_t area() const {
        return isEmpty() ? 0 : (size_t)width() * height();
    }
    size_t offset(int x, int y) const {
        return (size_t)(top - 1 - y) * width() + (x - left);
    }
    PixelRect intersected(const PixelRect& other) const {
        PixelRect r = { std::max(left, other.left), std::max(bottom, other.bottom),
                        std::min(right, other.right), std::min(top, other.top) };
        if (r.isEmpty())
            r.right = r.left, r.top = r.bottom;
        return r;
    }
};

/// From the units of the current step to pixels
struct Transform
{
    double xx, yx, xy, yy, dx, dy;

    void apply(double x, double y, double& rx, double& ry) const {
        rx = xx * x + xy * y + dx;
        ry = yx * x + yy * y + dy;
    }
    /// first t, then this
    Transform after(const Transform& t) const {
        Transform r;
        r.xx = xx * t.xx + xy * t.yx;
        r.yx = yx * t.xx + yy * t.yx;
        r.xy = xx * t.xy + xy * t.yy;
        r.yy = yx * t.xy + yy * t.yy;
        apply(t.dx, t.dy, r.dx, r.dy);
        return r;
    }
    bool invert(Transform& r) const {
        double det = xx * yy - xy * yx;
        if (!isfinite(det) || fabs(det) < 1e-18)
            return false;
        r.xx = yy / det;
        r.yx = -yx / det;
        r.xy = -xy / det;
        r.yy = xx / det;
        r.dx = -(r.xx * dx + r.xy * dy);
        r.dy = -(r.yx * dx + r.yy * dy);
        return true;
    }
};

/// Where can be drawn now: one byte for each pixel of rect, NULL if all of it
struct Clip
{
    PixelRect rect;
    lUInt8* coverage;
};

/// BGRA, premultiplied
struct Layer
{
    PixelRect rect;
    lUInt8* pixels;
};

/// Premultiplied, 0..255
struct Color
{
    float b, g, r, a;
};

const Color TRANSPARENT_COLOR = { 0, 0, 0, 0 };

Color premultiplied(hb_color_t color) {
    float a = hb_color_get_alpha(color);
    Color c = { hb_color_get_blue(color) * a / 255, hb_color_get_green(color) * a / 255, hb_color_get_red(color) * a / 255, a };
    return c;
}

/// The colors of a gradient
class ColorLine
{
    struct Stop
    {
        float offset;
        Color color;
    };
    Stop* _stops;
    unsigned _count;
    hb_paint_extend_t _extend;

    static bool isBefore(const Stop& a, const Stop& b) {
        return a.offset < b.offset;
    }
    static bool isAfter(double t, const Stop& stop) {
        return t < stop.offset;
    }
    ColorLine(const ColorLine&);
    ColorLine& operator=(const ColorLine&);
public:
    ColorLine(hb_color_line_t* line)
            : _stops(NULL)
            , _count(0)
            , _extend(hb_color_line_get_extend(line)) {
        unsigned count = hb_color_line_get_color_stops(line, 0, NULL, NULL);
        if (count == 0)
            return;
        hb_color_stop_t* stops = (hb_color_stop_t*)calloc(count, sizeof(hb_color_stop_t));
        _stops = (Stop*)malloc(count * sizeof(Stop));
        if (stops && _stops) {
            hb_color_line_get_color_stops(line, 0, &count, stops);
            for (_count = 0; _count < count; _count++) {
                _stops[_count].offset = stops[_count].offset;
                _stops[_count].color = premultiplied(stops[_count].color);
            }
            std::stable_sort(_stops, _stops + _count, isBefore);
        }
        free(stops);
    }
    ~ColorLine() {
        free(_stops);
    }
    unsigned count() const {
        return _count;
    }
    /// If all colors are at one place, only PAD says what is around it
    bool canBeDrawn() const {
        return _count > 0 && (_extend == HB_PAINT_EXTEND_PAD || _stops[_count - 1].offset > _stops[0].offset);
    }
    bool isPadded() const {
        return _extend == HB_PAINT_EXTEND_PAD;
    }
    Color at(double t) const {
        if (!isfinite(t))
            return TRANSPARENT_COLOR;
        double first = _stops[0].offset;
        double length = _stops[_count - 1].offset - first;
        if (_extend != HB_PAINT_EXTEND_PAD) {
            double n = (t - first) / length;
            if (_extend == HB_PAINT_EXTEND_REPEAT) {
                n -= floor(n);
            } else {
                n -= 2 * floor(n / 2);
                if (n > 1)
                    n = 2 - n;
            }
            t = first + n * length;
        }
        const Stop* next = std::upper_bound(_stops, _stops + _count, t, isAfter);
        if (next == _stops)
            return next->color;
        const Stop* prev = next - 1;
        if (next == _stops + _count)
            return prev->color;
        float n = (float)((t - prev->offset) / (next->offset - prev->offset));
        const Color &p = prev->color, &q = next->color;
        Color c = { p.b + (q.b - p.b) * n, p.g + (q.g - p.g) * n, p.r + (q.r - p.r) * n, p.a + (q.a - p.a) * n };
        return c;
    }
};

struct SolidFill
{
    Color color;
    Color at(double, double) const {
        return color;
    }
};

struct LinearFill
{
    const ColorLine& line;
    double x0, y0, dx, dy; // t is the scalar product of (point - 0) and d
    Color at(double x, double y) const {
        return line.at((x - x0) * dx + (y - y0) * dy);
    }
};

/// All circles between circle 0 (t = 0) and circle 1 (t = 1), and on in both directions; those with a larger t are above
struct RadialFill
{
    const ColorLine& line;
    double x0, y0, r0, dx, dy, dr;
    Color at(double x, double y) const {
        x -= x0;
        y -= y0;
        double a = dx * dx + dy * dy - dr * dr;
        double b = x * dx + y * dy + r0 * dr;
        double c = x * x + y * y - r0 * r0;
        if (fabs(a) <= 1e-9 * (dx * dx + dy * dy + dr * dr)) {
            if (b == 0)
                return TRANSPARENT_COLOR;
            double t = c / (2 * b);
            return r0 + t * dr >= 0 ? line.at(t) : TRANSPARENT_COLOR;
        }
        double root = b * b - a * c;
        if (!(root >= 0))
            return TRANSPARENT_COLOR;
        root = sqrt(root);
        double t1 = (b + root) / a, t2 = (b - root) / a;
        if (t1 < t2)
            std::swap(t1, t2);
        if (r0 + t1 * dr >= 0)
            return line.at(t1);
        if (r0 + t2 * dr >= 0)
            return line.at(t2);
        return TRANSPARENT_COLOR;
    }
};

struct SweepFill
{
    const ColorLine& line;
    double x0, y0, start, length;
    Color at(double x, double y) const {
        double angle = atan2(y - y0, x - x0);
        if (angle < 0)
            angle += 2 * M_PI;
        if (length == 0) // two colors with a sharp edge
            return line.at(angle < start ? -HUGE_OFFSET : HUGE_OFFSET);
        return line.at((angle - start) / length);
    }
    static const int HUGE_OFFSET = 1000000;
};

// Blending as in the "Compositing and Blending Level 1" of the W3C, which the format refers to. Numbers are 0..1.

float blendChannel(hb_paint_composite_mode_t mode, float s, float d) {
    switch (mode) {
        case HB_PAINT_COMPOSITE_MODE_MULTIPLY:
            return s * d;
        case HB_PAINT_COMPOSITE_MODE_SCREEN:
            return s + d - s * d;
        case HB_PAINT_COMPOSITE_MODE_OVERLAY:
            return blendChannel(HB_PAINT_COMPOSITE_MODE_HARD_LIGHT, d, s);
        case HB_PAINT_COMPOSITE_MODE_DARKEN:
            return std::min(s, d);
        case HB_PAINT_COMPOSITE_MODE_LIGHTEN:
            return std::max(s, d);
        case HB_PAINT_COMPOSITE_MODE_COLOR_DODGE:
            return d <= 0 ? 0 : (s >= 1 ? 1 : std::min(1.f, d / (1 - s)));
        case HB_PAINT_COMPOSITE_MODE_COLOR_BURN:
            return d >= 1 ? 1 : (s <= 0 ? 0 : 1 - std::min(1.f, (1 - d) / s));
        case HB_PAINT_COMPOSITE_MODE_HARD_LIGHT:
            return s <= .5f ? 2 * s * d : 1 - 2 * (1 - s) * (1 - d);
        case HB_PAINT_COMPOSITE_MODE_SOFT_LIGHT: {
            if (s <= .5f)
                return d - (1 - 2 * s) * d * (1 - d);
            float e = d <= .25f ? ((16 * d - 12) * d + 4) * d : sqrtf(d);
            return d + (2 * s - 1) * (e - d);
        }
        case HB_PAINT_COMPOSITE_MODE_DIFFERENCE:
            return fabsf(s - d);
        case HB_PAINT_COMPOSITE_MODE_EXCLUSION:
            return s + d - 2 * s * d;
        default:
            return s;
    }
}

float luminosity(const float c[3]) { // blue, green, red
    return .11f * c[0] + .59f * c[1] + .3f * c[2];
}

float saturation(const float c[3]) {
    return std::max(c[0], std::max(c[1], c[2])) - std::min(c[0], std::min(c[1], c[2]));
}

void setLuminosity(float c[3], float lum) {
    float d = lum - luminosity(c);
    for (int i = 0; i < 3; i++)
        c[i] += d;
    float l = luminosity(c);
    float low = std::min(c[0], std::min(c[1], c[2]));
    float high = std::max(c[0], std::max(c[1], c[2]));
    for (int i = 0; i < 3; i++) {
        if (low < 0 && l > low)
            c[i] = l + (c[i] - l) * l / (l - low);
        if (high > 1 && high > l)
            c[i] = l + (c[i] - l) * (1 - l) / (high - l);
    }
}

void setSaturation(float c[3], float sat) {
    float low = std::min(c[0], std::min(c[1], c[2]));
    float range = saturation(c);
    for (int i = 0; i < 3; i++)
        c[i] = range > 0 ? (c[i] - low) * sat / range : 0;
}

void blendHsl(hb_paint_composite_mode_t mode, const float s[3], const float d[3], float res[3]) {
    switch (mode) {
        case HB_PAINT_COMPOSITE_MODE_HSL_HUE:
            memcpy(res, s, 3 * sizeof(float));
            setSaturation(res, saturation(d));
            setLuminosity(res, luminosity(d));
            break;
        case HB_PAINT_COMPOSITE_MODE_HSL_SATURATION:
            memcpy(res, d, 3 * sizeof(float));
            setSaturation(res, saturation(s));
            setLuminosity(res, luminosity(d));
            break;
        case HB_PAINT_COMPOSITE_MODE_HSL_COLOR:
            memcpy(res, s, 3 * sizeof(float));
            setLuminosity(res, luminosity(d));
            break;
        default: // HSL_LUMINOSITY
            memcpy(res, d, 3 * sizeof(float));
            setLuminosity(res, luminosity(s));
            break;
    }
}

/// Source and destination are premultiplied, the result too
void composite(hb_paint_composite_mode_t mode, const float s[4], const float d[4], float res[4]) {
    float sa = s[3], da = d[3];
    float fs, fd; // how much of each one is seen
    switch (mode) {
        case HB_PAINT_COMPOSITE_MODE_CLEAR:
            fs = 0, fd = 0;
            break;
        case HB_PAINT_COMPOSITE_MODE_SRC:
            fs = 1, fd = 0;
            break;
        case HB_PAINT_COMPOSITE_MODE_DEST:
            fs = 0, fd = 1;
            break;
        case HB_PAINT_COMPOSITE_MODE_SRC_OVER:
            fs = 1, fd = 1 - sa;
            break;
        case HB_PAINT_COMPOSITE_MODE_DEST_OVER:
            fs = 1 - da, fd = 1;
            break;
        case HB_PAINT_COMPOSITE_MODE_SRC_IN:
            fs = da, fd = 0;
            break;
        case HB_PAINT_COMPOSITE_MODE_DEST_IN:
            fs = 0, fd = sa;
            break;
        case HB_PAINT_COMPOSITE_MODE_SRC_OUT:
            fs = 1 - da, fd = 0;
            break;
        case HB_PAINT_COMPOSITE_MODE_DEST_OUT:
            fs = 0, fd = 1 - sa;
            break;
        case HB_PAINT_COMPOSITE_MODE_SRC_ATOP:
            fs = da, fd = 1 - sa;
            break;
        case HB_PAINT_COMPOSITE_MODE_DEST_ATOP:
            fs = 1 - da, fd = sa;
            break;
        case HB_PAINT_COMPOSITE_MODE_XOR:
            fs = 1 - da, fd = 1 - sa;
            break;
        case HB_PAINT_COMPOSITE_MODE_PLUS:
            fs = 1, fd = 1;
            break;
        default: {
            float cs[3], cd[3], blended[3];
            for (int i = 0; i < 3; i++) {
                cs[i] = sa > 0 ? std::min(1.f, s[i] / sa) : 0;
                cd[i] = da > 0 ? std::min(1.f, d[i] / da) : 0;
            }
            if (mode >= HB_PAINT_COMPOSITE_MODE_HSL_HUE) {
                blendHsl(mode, cs, cd, blended);
            } else {
                for (int i = 0; i < 3; i++)
                    blended[i] = blendChannel(mode, cs[i], cd[i]);
            }
            res[3] = sa + da - sa * da;
            for (int i = 0; i < 3; i++)
                res[i] = s[i] * (1 - da) + d[i] * (1 - sa) + sa * da * blended[i];
            return;
        }
    }
    for (int i = 0; i < 4; i++)
        res[i] = std::min(1.f, s[i] * fs + d[i] * fd);
}

class ColrV1Painter
{
    FT_Face _face;
    Transform _transforms[MAX_TRANSFORMS];
    Clip _clips[MAX_CLIPS];
    Layer _layers[MAX_LAYERS];
    int _transformCount;
    int _clipCount;
    int _layerCount;
    size_t _memory;
    // Pixels that may still be drawn. Damaged fonts can ask for hours of work.
    size_t _budget;
    bool _failed;

    ColrV1Painter(const ColrV1Painter&);
    ColrV1Painter& operator=(const ColrV1Painter&);

    bool spend(size_t work) {
        if (work > _budget)
            _failed = true;
        else
            _budget -= work;
        return !_failed;
    }

    lUInt8* allocate(size_t size) {
        if (_failed || _memory + size > MAX_MEMORY) {
            _failed = true;
            return NULL;
        }
        lUInt8* p = (lUInt8*)calloc(size ? size : 1, 1);
        if (p)
            _memory += size;
        else
            _failed = true;
        return p;
    }

    void release(lUInt8* p, size_t size) {
        if (p) {
            free(p);
            _memory -= size;
        }
    }

    const Clip& clip() const {
        return _clips[_clipCount - 1];
    }

    void addClip(const PixelRect& rect, lUInt8* coverage) {
        if (_failed || _clipCount >= MAX_CLIPS) {
            _failed = true;
            release(coverage, rect.area());
            return;
        }
        _clips[_clipCount].rect = rect;
        _clips[_clipCount].coverage = coverage;
        _clipCount++;
    }

    void addLayer(const PixelRect& rect) {
        lUInt8* pixels = _layerCount < MAX_LAYERS && spend(rect.area()) ? allocate(rect.area() * 4) : NULL;
        if (!pixels) {
            _failed = true;
            return;
        }
        _layers[_layerCount].rect = rect;
        _layers[_layerCount].pixels = pixels;
        _layerCount++;
    }

    /// Allow drawing only inside of the outline, given in 1/64 of a pixel, and of the current clip
    void clipToOutline(FT_Outline* outline) {
        FT_BBox box;
        FT_Outline_Get_CBox(outline, &box);
        PixelRect rect = { (int)(box.xMin >> 6), (int)(box.yMin >> 6), (int)((box.xMax + 63) >> 6), (int)((box.yMax + 63) >> 6) };
        const Clip& outer = clip();
        rect = rect.intersected(outer.rect);
        if (!spend(rect.area() + outline->n_points))
            return;
        lUInt8* coverage = NULL;
        if (!rect.isEmpty()) {
            coverage = allocate(rect.area());
            if (!coverage)
                return;
            FT_Bitmap bitmap;
            memset(&bitmap, 0, sizeof(bitmap));
            bitmap.width = rect.width();
            bitmap.rows = rect.height();
            bitmap.pitch = rect.width();
            bitmap.buffer = coverage;
            bitmap.num_grays = 256;
            bitmap.pixel_mode = FT_PIXEL_MODE_GRAY;
            FT_Outline_Translate(outline, -rect.left * 64, -rect.bottom * 64);
            if (FT_Outline_Get_Bitmap(_face->glyph->library, outline, &bitmap)) {
                release(coverage, rect.area());
                _failed = true;
                return;
            }
            if (outer.coverage) {
                lUInt8* p = coverage;
                for (int y = rect.top - 1; y >= rect.bottom; y--) {
                    const lUInt8* q = outer.coverage + outer.rect.offset(rect.left, y);
                    for (int x = rect.left; x < rect.right; x++, p++, q++)
                        *p = (lUInt8)div255(*p * *q);
                }
            }
        }
        addClip(rect, coverage);
    }

    /// Set the point of an outline. Far outside of the glyph it doesn't matter where, but FreeType's numbers must not overflow.
    void setPoint(FT_Vector& point, double x, double y) {
        double px, py;
        _transforms[_transformCount - 1].apply(x, y, px, py);
        if (!isfinite(px) || !isfinite(py)) {
            _failed = true;
            return;
        }
        const double limit = 8 * MAX_GLYPH_SIDE;
        point.x = (FT_Pos)lround(std::max(-limit, std::min(limit, px)) * 64);
        point.y = (FT_Pos)lround(std::max(-limit, std::min(limit, py)) * 64);
    }

    template <class F>
    void fill(const F& source) {
        const Clip& c = clip();
        Layer& layer = _layers[_layerCount - 1];
        Transform toSource;
        if (!_transforms[_transformCount - 1].invert(toSource) || !spend(c.rect.area()))
            return;
        for (int y = c.rect.top - 1; y >= c.rect.bottom; y--) {
            lUInt8* p = layer.pixels + layer.rect.offset(c.rect.left, y) * 4;
            const lUInt8* cover = c.coverage ? c.coverage + c.rect.offset(c.rect.left, y) : NULL;
            for (int x = c.rect.left; x < c.rect.right; x++, p += 4) {
                lUInt32 n = cover ? *cover++ : 255;
                if (n == 0)
                    continue;
                double sx, sy;
                toSource.apply(x + .5, y + .5, sx, sy);
                Color color = source.at(sx, sy);
                lUInt32 a = div255((lUInt32)(color.a + .5f) * n);
                p[0] = (lUInt8)(div255((lUInt32)(color.b + .5f) * n) + div255(p[0] * (255 - a)));
                p[1] = (lUInt8)(div255((lUInt32)(color.g + .5f) * n) + div255(p[1] * (255 - a)));
                p[2] = (lUInt8)(div255((lUInt32)(color.r + .5f) * n) + div255(p[2] * (255 - a)));
                p[3] = (lUInt8)(a + div255(p[3] * (255 - a)));
            }
        }
    }

    /// Draw a layer onto the one below, inside of the current clip, which has the same rectangle
    void drawLayer(const Layer& source, const Layer& target, hb_paint_composite_mode_t mode) {
        const Clip& c = clip();
        if (!spend(c.rect.area() * (mode == HB_PAINT_COMPOSITE_MODE_SRC_OVER ? 1 : 2)))
            return;
        const lUInt8* s = source.pixels;
        const lUInt8* cover = c.coverage;
        for (int y = c.rect.top - 1; y >= c.rect.bottom; y--) {
            lUInt8* d = target.pixels + target.rect.offset(c.rect.left, y) * 4;
            for (int x = c.rect.left; x < c.rect.right; x++, s += 4, d += 4) {
                lUInt32 n = cover ? *cover++ : 255;
                if (n == 0)
                    continue;
                if (mode == HB_PAINT_COMPOSITE_MODE_SRC_OVER) {
                    lUInt32 a = div255(s[3] * n);
                    for (int i = 0; i < 4; i++)
                        d[i] = (lUInt8)(div255(s[i] * n) + div255(d[i] * (255 - a)));
                    continue;
                }
                float fs[4], fd[4], res[4];
                for (int i = 0; i < 4; i++) {
                    fs[i] = s[i] / 255.f;
                    fd[i] = d[i] / 255.f;
                }
                composite(mode, fs, fd, res);
                float k = n / 255.f;
                for (int i = 0; i < 4; i++) {
                    float v = fd[i] + (res[i] - fd[i]) * k;
                    d[i] = (lUInt8)(std::max(0.f, std::min(1.f, v)) * 255 + .5f);
                }
                // Rounding must not make a color brighter than its alpha allows
                for (int i = 0; i < 3; i++)
                    d[i] = std::min(d[i], d[3]);
            }
        }
    }

    // ---- Called by HarfBuzz

    static ColrV1Painter* self(void* data) {
        return (ColrV1Painter*)data;
    }

    static void pushTransform(hb_paint_funcs_t*, void* data, float xx, float yx, float xy, float yy, float dx, float dy, void*) {
        ColrV1Painter* p = self(data);
        if (p->_failed || p->_transformCount >= MAX_TRANSFORMS) {
            p->_failed = true;
            return;
        }
        Transform t = { xx, yx, xy, yy, dx, dy };
        p->_transforms[p->_transformCount] = p->_transforms[p->_transformCount - 1].after(t);
        p->_transformCount++;
    }

    static void popTransform(hb_paint_funcs_t*, void* data, void*) {
        ColrV1Painter* p = self(data);
        if (!p->_failed && p->_transformCount > 1)
            p->_transformCount--;
    }

    static void pushClipGlyph(hb_paint_funcs_t*, void* data, hb_codepoint_t glyph, hb_font_t* font, void*) {
        ColrV1Painter* p = self(data);
        if (p->_failed)
            return;
        // Not hinted: that would move the parts of the picture against each other
        if (FT_Load_Glyph(p->_face, glyph, FT_LOAD_NO_SCALE | FT_LOAD_NO_BITMAP) || p->_face->glyph->format != FT_GLYPH_FORMAT_OUTLINE) {
            // As if it had no outline: nothing can be drawn inside of it
            PixelRect nothing = { 0, 0, 0, 0 };
            p->addClip(nothing, NULL);
            return;
        }
        FT_Outline* outline = &p->_face->glyph->outline;
        int xScale, yScale;
        hb_font_get_scale(font, &xScale, &yScale);
        double unitsPerEm = p->_face->units_per_EM ? p->_face->units_per_EM : 1000;
        for (int i = 0; i < outline->n_points; i++) {
            FT_Vector& point = outline->points[i];
            p->setPoint(point, point.x * xScale / unitsPerEm, point.y * yScale / unitsPerEm);
        }
        p->clipToOutline(outline);
    }

    static void pushClipRectangle(hb_paint_funcs_t*, void* data, float xmin, float ymin, float xmax, float ymax, void*) {
        ColrV1Painter* p = self(data);
        if (p->_failed)
            return;
        FT_Outline outline;
        if (FT_Outline_New(p->_face->glyph->library, 4, 1, &outline)) {
            p->_failed = true;
            return;
        }
        const float xs[4] = { xmin, xmin, xmax, xmax };
        const float ys[4] = { ymin, ymax, ymax, ymin };
        for (int i = 0; i < 4; i++) {
            p->setPoint(outline.points[i], xs[i], ys[i]);
            outline.tags[i] = FT_CURVE_TAG_ON;
        }
        outline.contours[0] = 3;
        const Transform& t = p->_transforms[p->_transformCount - 1];
        if ((t.xy == 0 && t.yx == 0) || (t.xx == 0 && t.yy == 0)) {
            // Usually it is the box around the glyph. Pixels that are partly outside are drawn whole, else the edge of
            // the glyph would be thinned a second time.
            FT_Pos x[4], y[4];
            for (int i = 0; i < 4; i++) {
                FT_Vector& point = outline.points[i];
                const FT_Vector& opposite = outline.points[(i + 2) % 4];
                x[i] = point.x > opposite.x ? (point.x + 63) & -64 : point.x & -64;
                y[i] = point.y > opposite.y ? (point.y + 63) & -64 : point.y & -64;
            }
            for (int i = 0; i < 4; i++) {
                outline.points[i].x = x[i];
                outline.points[i].y = y[i];
            }
        }
        if (!p->_failed)
            p->clipToOutline(&outline);
        FT_Outline_Done(p->_face->glyph->library, &outline);
    }

    static void popClip(hb_paint_funcs_t*, void* data, void*) {
        self(data)->removeClip();
    }

    void removeClip() {
        if (_failed || _clipCount <= 1)
            return;
        _clipCount--;
        release(_clips[_clipCount].coverage, _clips[_clipCount].rect.area());
    }

    static void solidColor(hb_paint_funcs_t*, void* data, hb_bool_t, hb_color_t color, void*) {
        ColrV1Painter* p = self(data);
        if (p->_failed)
            return;
        SolidFill source = { premultiplied(color) };
        p->fill(source);
    }

    static void linearGradient(hb_paint_funcs_t*, void* data, hb_color_line_t* colors, float x0, float y0, float x1, float y1, float x2, float y2, void*) {
        ColrV1Painter* p = self(data);
        if (p->_failed)
            return;
        ColorLine line(colors);
        if (!p->spend(line.count()) || !line.canBeDrawn())
            return;
        // The colors change at a right angle to the line from point 0 to point 2
        double nx = (double)y2 - y0, ny = (double)x0 - x2;
        double d = nx * ((double)x1 - x0) + ny * ((double)y1 - y0);
        if (!isfinite(d) || fabs(d) < 1e-6)
            return;
        LinearFill source = { line, x0, y0, nx / d, ny / d };
        p->fill(source);
    }

    static void radialGradient(hb_paint_funcs_t*, void* data, hb_color_line_t* colors, float x0, float y0, float r0, float x1, float y1, float r1, void*) {
        ColrV1Painter* p = self(data);
        if (p->_failed)
            return;
        ColorLine line(colors);
        if (!p->spend(line.count()) || !line.canBeDrawn())
            return;
        if (x0 == x1 && y0 == y1 && r0 == r1)
            return;
        RadialFill source = { line, x0, y0, r0, (double)x1 - x0, (double)y1 - y0, (double)r1 - r0 };
        p->fill(source);
    }

    static void sweepGradient(hb_paint_funcs_t*, void* data, hb_color_line_t* colors, float x0, float y0, float start, float end, void*) {
        ColrV1Painter* p = self(data);
        if (p->_failed)
            return;
        ColorLine line(colors);
        if (!p->spend(line.count()) || !line.canBeDrawn())
            return;
        if (start == end && !line.isPadded())
            return;
        SweepFill source = { line, x0, y0, start, (double)end - start };
        p->fill(source);
    }

    static void pushGroup(hb_paint_funcs_t*, void* data, void*) {
        ColrV1Painter* p = self(data);
        if (p->_failed)
            return;
        // The clip is applied once, when the layer is done. Else its smooth edge would be thinned twice.
        PixelRect rect = p->clip().rect;
        p->addClip(rect, NULL);
        p->addLayer(rect);
    }

    static void popGroup(hb_paint_funcs_t*, void* data, hb_paint_composite_mode_t mode, void*) {
        ColrV1Painter* p = self(data);
        if (p->_failed || p->_layerCount <= 1)
            return;
        p->removeClip();
        const Layer& layer = p->_layers[p->_layerCount - 1];
        p->drawLayer(layer, p->_layers[p->_layerCount - 2], mode);
        p->release(layer.pixels, layer.rect.area() * 4);
        p->_layerCount--;
    }

    struct Functions
    {
        hb_paint_funcs_t* funcs;
        Functions()
                : funcs(hb_paint_funcs_create()) {
            hb_paint_funcs_set_push_transform_func(funcs, pushTransform, NULL, NULL);
            hb_paint_funcs_set_pop_transform_func(funcs, popTransform, NULL, NULL);
            hb_paint_funcs_set_push_clip_glyph_func(funcs, pushClipGlyph, NULL, NULL);
            hb_paint_funcs_set_push_clip_rectangle_func(funcs, pushClipRectangle, NULL, NULL);
            hb_paint_funcs_set_pop_clip_func(funcs, popClip, NULL, NULL);
            hb_paint_funcs_set_color_func(funcs, solidColor, NULL, NULL);
            hb_paint_funcs_set_linear_gradient_func(funcs, linearGradient, NULL, NULL);
            hb_paint_funcs_set_radial_gradient_func(funcs, radialGradient, NULL, NULL);
            hb_paint_funcs_set_sweep_gradient_func(funcs, sweepGradient, NULL, NULL);
            hb_paint_funcs_set_push_group_func(funcs, pushGroup, NULL, NULL);
            hb_paint_funcs_set_pop_group_func(funcs, popGroup, NULL, NULL);
            hb_paint_funcs_make_immutable(funcs);
        }
        ~Functions() {
            hb_paint_funcs_destroy(funcs);
        }
    };

public:
    ColrV1Painter(FT_Face face, const PixelRect& rect)
            : _face(face)
            , _transformCount(1)
            , _clipCount(0)
            , _layerCount(0)
            , _memory(0)
            , _budget(std::min<size_t>(64 * rect.area() + 4000000, 64000000))
            , _failed(false) {
        // The units of HarfBuzz are 1/64 of a pixel, as FreeType's
        Transform toPixels = { 1 / 64., 0, 0, 1 / 64., 0, 0 };
        _transforms[0] = toPixels;
        addClip(rect, NULL);
        addLayer(rect);
    }

    ~ColrV1Painter() {
        for (int i = 0; i < _clipCount; i++)
            free(_clips[i].coverage);
        for (int i = 0; i < _layerCount; i++)
            free(_layers[i].pixels);
    }

    /// The picture, NULL if it can't be drawn
    const Layer* draw(hb_font_t* font, FT_UInt glyph) {
        static const Functions functions;
        if (_failed || !hb_font_paint_glyph_or_fail(font, glyph, functions.funcs, this, 0, HB_COLOR(0, 0, 0, 255)) || _failed)
            return NULL;
        return &_layers[0];
    }
};

/// Where the glyph can have pixels. False if it is too large.
bool getGlyphRect(FT_Face face, FT_UInt glyph, PixelRect& rect) {
    // Without a box: far more than any emoji needs
    int em = std::max<int>(1, std::max(face->size->metrics.x_ppem, face->size->metrics.y_ppem));
    if (em > MAX_GLYPH_SIDE)
        return false;
    PixelRect most = { -em, -em, 2 * em, 2 * em };
    FT_ClipBox box;
    if (FT_Get_Color_Glyph_ClipBox(face, glyph, &box)) {
        PixelRect r;
        r.left = (int)(std::min(box.bottom_left.x, box.top_right.x) >> 6);
        r.bottom = (int)(std::min(box.bottom_left.y, box.top_right.y) >> 6);
        r.right = (int)((std::max(box.bottom_left.x, box.top_right.x) + 63) >> 6);
        r.top = (int)((std::max(box.bottom_left.y, box.top_right.y) + 63) >> 6);
        // A joined emoji can be several times as wide as one
        most.left = -8 * em;
        most.right = 8 * em;
        rect = r.intersected(most);
    } else {
        rect = most;
    }
    return rect.width() <= MAX_GLYPH_SIDE && rect.height() <= MAX_GLYPH_SIDE;
}

/// Without the empty edges
PixelRect usedRect(const Layer& layer) {
    const PixelRect& r = layer.rect;
    PixelRect used = { r.right, r.top, r.left, r.bottom };
    const lUInt8* p = layer.pixels + 3;
    for (int y = r.top - 1; y >= r.bottom; y--) {
        for (int x = r.left; x < r.right; x++, p += 4) {
            if (*p) {
                used.left = std::min(used.left, x);
                used.right = std::max(used.right, x + 1);
                used.bottom = std::min(used.bottom, y);
                used.top = std::max(used.top, y + 1);
            }
        }
    }
    if (used.isEmpty()) {
        PixelRect nothing = { 0, 0, 0, 0 };
        return nothing;
    }
    return used;
}

} // namespace

#endif // DRAW_COLRV1 == 1

LVFontGlyphCacheItem* LVDrawColrV1Glyph(FT_Face face, hb_font_t* hb_font, FT_UInt glyph,
                                        LVFontLocalGlyphCache* local_cache, LVFontGlyphCacheKeyType key, lUInt16 advance) {
#if DRAW_COLRV1 == 1
    if (!hb_font || !FT_HAS_COLOR(face) || !FT_IS_SCALABLE(face))
        return NULL;
    FT_OpaquePaint paint;
    memset(&paint, 0, sizeof(paint));
    if (!FT_Get_Color_Glyph_Paint(face, glyph, FT_COLOR_NO_ROOT_TRANSFORM, &paint))
        return NULL;
    PixelRect rect;
    if (!getGlyphRect(face, glyph, rect))
        return NULL;
    // Too large for the stack of a thread
    ColrV1Painter* painter = new ColrV1Painter(face, rect);
    LVFontGlyphCacheItem* item = NULL;
    const Layer* picture = painter->draw(hb_font, glyph);
    if (picture) {
        PixelRect used = usedRect(*picture);
        int pitch = used.width() * 4;
        item = LVFontGlyphCacheItem::newItem(local_cache, key, used.width(), used.height(), pitch, pitch * used.height());
        if (item) {
            item->bmp_fmt = BMP_PIXEL_FORMAT_BGRA;
            item->origin_x = (lInt16)used.left;
            item->origin_y = (lInt16)used.top;
            item->advance = advance;
            for (int row = 0; row < used.height(); row++)
                memcpy(item->bmp + row * pitch, picture->pixels + picture->rect.offset(used.left, used.top - 1 - row) * 4, pitch);
        }
    }
    delete painter;
    return item;
#else
    CR_UNUSED2(face, hb_font);
    CR_UNUSED2(glyph, local_cache);
    CR_UNUSED2(key, advance);
    return NULL;
#endif
}

#endif // (USE_FREETYPE == 1) && (USE_HARFBUZZ == 1)
