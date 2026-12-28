/* Writes ICU's simple case folding as a C table: what Android's LIKE (SQLite's ICU extension) compares with. */
#include <stdio.h>
#include <unicode/uchar.h>
int main(void) {
    printf("static const unsigned FOLD[][2] = {\n");
    for (UChar32 c = 0; c <= 0x10FFFF; c++) {
        UChar32 f = u_foldCase(c, U_FOLD_CASE_DEFAULT);
        if (f != c) printf("{0x%X,0x%X},\n", (unsigned)c, (unsigned)f);
    }
    printf("};\n");
    return 0;
}
