#include <stdint.h>

// Quad-precision (IEEE 128-bit float) compare builtins missing from VNDK.
// Sharp's camera.qcom.so (arm64) references them; implement on raw bit patterns.
#if defined(__SIZEOF_INT128__)

static int tfcmp(long double a, long double b) {
    union { long double f; __uint128_t i; } ua = {.f = a}, ub = {.f = b};
    __uint128_t ma = ua.i << 1, mb = ub.i << 1;
    int sa = (int)(ua.i >> 127), sb = (int)(ub.i >> 127);
    if (ma == 0 && mb == 0) return 0;          // both zero
    if (sa != sb) return sa ? -1 : 1;
    if (ma == mb) return 0;
    int r = (ma < mb) ? -1 : 1;
    return sa ? -r : r;
}

static int tfisnan(long double a) {
    union { long double f; __uint128_t i; } u = {.f = a};
    __uint128_t abs = u.i & ~((__uint128_t)1 << 127);
    __uint128_t exp_mask = ((__uint128_t)0x7fff << 112);
    return (abs & exp_mask) == exp_mask && (abs << 16) != 0;
}

#endif

extern "C" {
#if defined(__SIZEOF_INT128__)
int __lttf2(long double a, long double b) {
    if (tfisnan(a) || tfisnan(b)) return 1;
    int r = tfcmp(a, b);
    return r < 0 ? -1 : (r > 0 ? 1 : 0);
}
int __letf2(long double a, long double b) { return __lttf2(a, b); }
int __gttf2(long double a, long double b) {
    if (tfisnan(a) || tfisnan(b)) return -1;
    return tfcmp(a, b);
}
int __getf2(long double a, long double b) { return __gttf2(a, b); }
int __eqtf2(long double a, long double b) {
    if (tfisnan(a) || tfisnan(b)) return 1;
    return tfcmp(a, b);
}
int __netf2(long double a, long double b) { return __eqtf2(a, b); }
int __unordtf2(long double a, long double b) {
    return tfisnan(a) || tfisnan(b) ? 1 : tfcmp(a, b);
}
#endif
}
