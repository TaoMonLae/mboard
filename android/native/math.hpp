#pragma once
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <vector>

#if defined(__aarch64__)
#include <arm_neon.h>
#elif defined(__SSE2__)
#include <emmintrin.h>
#endif

namespace mboard {
using Floats = std::vector<float>;
using Weight = const uint16_t *;

inline float toFloat(uint16_t bf16) {
    const uint32_t bits = uint32_t(bf16) << 16;
    float result;
    std::memcpy(&result, &bits, sizeof(bits));
    return result;
}

inline void expand(Weight source, float *dest, size_t count) {
    for (size_t i = 0; i < count; ++i) dest[i] = toFloat(source[i]);
}

#if defined(__aarch64__)
using V = float32x4_t;
inline V zero() { return vdupq_n_f32(0.f); }
inline V load(const float *x) { return vld1q_f32(x); }
inline V add(V a, V b) { return vaddq_f32(a, b); }
inline V mac(V s, V a, V b) { return vfmaq_f32(s, a, b); }
inline float reduce(V a) { return vaddvq_f32(a); }
inline void loadWeights(Weight w, V &low, V &high) {
    const auto v = vld1q_u16(w);
    low = vreinterpretq_f32_u32(vshll_n_u16(vget_low_u16(v), 16));
    high = vreinterpretq_f32_u32(vshll_n_u16(vget_high_u16(v), 16));
}
#elif defined(__SSE2__)
using V = __m128;
inline V zero() { return _mm_setzero_ps(); }
inline V load(const float *x) { return _mm_loadu_ps(x); }
inline V add(V a, V b) { return _mm_add_ps(a, b); }
inline V mac(V s, V a, V b) { return _mm_add_ps(s, _mm_mul_ps(a, b)); }
inline float reduce(V a) {
    const auto halves = add(a, _mm_movehl_ps(a, a));
    return _mm_cvtss_f32(_mm_add_ss(halves, _mm_shuffle_ps(halves, halves, 1)));
}
inline void loadWeights(Weight w, V &low, V &high) {
    const auto v = _mm_loadu_si128(reinterpret_cast<const __m128i *>(w));
    low = _mm_castsi128_ps(_mm_unpacklo_epi16(_mm_setzero_si128(), v));
    high = _mm_castsi128_ps(_mm_unpackhi_epi16(_mm_setzero_si128(), v));
}
#endif

// Weights remain mapped as BF16. Reuse one decoded vector across up to
// four encoder rows. The one-token decoder never creates a projection tile.
template <int batch>
inline void projectBlock(const float *x, Weight weights, float *result, int out, int in) {
    for (int j = 0; j < out; ++j) {
        Weight row = weights + j * in;
#if defined(__aarch64__) || defined(__SSE2__)
        V a[batch], b[batch];
        for (int r = 0; r < batch; ++r) a[r] = b[r] = zero();
        for (int k = 0; k < in; k += 8) {
            V low, high;
            loadWeights(row + k, low, high);
            for (int r = 0; r < batch; ++r) {
                const float *q = x + r * in + k;
                a[r] = mac(a[r], low, load(q));
                b[r] = mac(b[r], high, load(q + 4));
            }
        }
        for (int r = 0; r < batch; ++r) result[r * out + j] = reduce(add(a[r], b[r]));
#else
        for (int r = 0; r < batch; ++r) {
            float sum = 0;
            for (int k = 0; k < in; ++k) sum += x[r * in + k] * toFloat(row[k]);
            result[r * out + j] = sum;
        }
#endif
    }
}

inline float dot(const float *a, const float *b, int count) {
    float sum = 0;
    for (int k = 0; k < count; ++k) sum += a[k] * b[k];
    return sum;
}
}  // namespace mboard
