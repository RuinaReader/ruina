#include "pdffmt.h"

#include <crlog.h>
#include <crsetup.h>
#include <lvstream.h>
#include <cstring>

bool DetectPdfFormat(LVStreamRef stream) {
    if (stream.isNull())
        return false;

    static const lUInt8 signature[] = { '%', 'P', 'D', 'F', '-' };
    lUInt8 header[sizeof(signature)] = { 0 };
    lvsize_t bytesRead = 0;

    stream->SetPos(0);
    if (stream->Read(header, sizeof(header), &bytesRead) != LVERR_OK || bytesRead != sizeof(header))
        return false;

    return 0 == memcmp(header, signature, sizeof(signature));
}

bool ImportPdfDocument(LVStreamRef stream, ldomDocument* doc, LVDocViewCallback* progressCallback,
                       CacheLoadingCallback* formatCallback) {
    (void)stream;
    (void)doc;
    (void)progressCallback;
    (void)formatCallback;
#if (USE_POPPLER == 1)
    CRLog::error("PDF support is enabled, but the fixed-layout PDF view is not implemented yet");
#else
    CRLog::error("PDF support requested without Poppler backend in the current native build");
#endif
    return false;
}
