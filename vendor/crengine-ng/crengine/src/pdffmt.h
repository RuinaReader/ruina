#ifndef PDFFMT_H
#define PDFFMT_H

#include <lvcontainer.h>

class ldomDocument;
class LVDocViewCallback;
class CacheLoadingCallback;

bool DetectPdfFormat(LVStreamRef stream);
bool ImportPdfDocument(LVStreamRef stream, ldomDocument* doc, LVDocViewCallback* progressCallback,
                       CacheLoadingCallback* formatCallback);

#endif // PDFFMT_H
