#pragma once
// Freococo MyanmarTTS + Vocos, single fixed voice. The pack order is defined in
// android/tools/prepare_read_aloud.py. Signed app resources only, no user-supplied graphs.
#include <algorithm>
#include <cmath>
#include <complex>
#include <cstdint>
#include <cstring>
#include <functional>
#include <random>
#include <stdexcept>
#include <string>
#include <vector>
#ifdef __APPLE__
#include <Accelerate/Accelerate.h>
#else
#include "Multiply.hpp"
#endif

namespace readaloud {
using Matrix = std::vector<float>;
using Stop = std::function<bool()>;
struct TooLong {};
struct Cancelled {};

struct Pack {
    const uint8_t *p, *end;
    const Stop &stop;

    template<typename T> const T *take(size_t n) {
        if (n > size_t(end - p) / sizeof(T)) throw std::runtime_error("Incomplete voice");
        auto result = reinterpret_cast<const T *>(p);
        p += n * sizeof(T);
        return result;
    }
    const float *get(int n) { return take<float>(n); }

    // Time-major, zero-padded 1D convolution. Process a weight tile at a time,
    // with no im2col expansion and no heap copy of the complete network.
    Matrix conv(const Matrix &x, int in, int out, int width = 1) {
        const int frames = int(x.size()) / in;
        auto weights = take<_Float16>(width * in * out);
        auto bias = get(out);
        Matrix y(frames * out);
        for (int i = 0; i < frames; i++) std::copy_n(bias, out, &y[i*out]);
#ifdef __APPLE__
        int tile = std::min(in, std::max(1, 131072 / out));
        Matrix w(tile * out);
#endif
        for (int k = 0; k < width; k++) {
            int offset = k - width / 2, rows = frames - std::abs(offset);
            if (rows <= 0) continue;
            const float *a = x.data() + std::max(0, offset) * in;
            float *c = y.data() + std::max(0, -offset) * out;
            auto b = weights + k * in * out;
            if (stop()) throw Cancelled();
#ifdef __APPLE__
            for (int j = 0; j < in; j += tile) {
                int n = std::min(tile, in - j);
                for (int m = 0; m < n*out; m++) w[m] = float(b[j*out+m]);
                cblas_sgemm(CblasRowMajor, CblasNoTrans, CblasNoTrans, rows, out, n,
                            1, a+j, in, w.data(), out, 1, c, out);
            }
#else
            multiply(a, b, c, rows, in, out);
#endif
        }
        return y;
    }
};

inline void normalize(Matrix &x, int dim, const float *scale, const float *shift,
                      float eps = 1e-5f, bool adaptive = false) {
    for (size_t i = 0; i < x.size(); i += dim) {
        auto row = &x[i];
        float mean = 0, variance = 0;
        for (int j = 0; j < dim; j++) mean += row[j];
        mean /= dim;
        for (int j = 0; j < dim; j++) { row[j] -= mean; variance += row[j]*row[j]; }
        float inv = 1 / std::sqrt(variance / dim + eps);
        for (int j = 0; j < dim; j++)
            row[j] = row[j] * inv * (scale[j] + float(adaptive)) + shift[j];
    }
}

inline void silu(Matrix &x) {
    for (auto &v : x) v /= 1 + std::exp(-v);
}

inline Matrix join(const Matrix &a, const Matrix &b, int frames) {
    int n = int(a.size()) / frames, m = int(b.size()) / frames;
    Matrix result(frames * (n+m));
    for (int i = 0; i < frames; i++) {
        std::copy_n(&a[i*n], n, &result[i*(n+m)]);
        std::copy_n(&b[i*m], m, &result[i*(n+m)+n]);
    }
    return result;
}

inline Matrix attention(Pack &p, const Matrix &x) {
    auto q = p.conv(x,256,256), k = p.conv(x,256,256), v = p.conv(x,256,256);
    int n = int(x.size())/256;
    Matrix y(x.size()), scores(n*n);
    for (int i = 0; i < n; i++) {
        for (int j = 0; j < 16; j++) {
            float theta = i * std::pow(10000.f, -j/16.f);
            float s = std::sin(theta), c = std::cos(theta);
            for (int h = 0; h < 256; h += 64) {
                for (auto a : {&q[i*256+h+j], &k[i*256+h+j]}) {
                    float t = a[0]*c - a[16]*s;
                    a[16] = a[16]*c + a[0]*s;
                    a[0] = t;
                }
            }
        }
    }
    for (int h = 0; h < 256; h += 64) {
#ifdef __APPLE__
        cblas_sgemm(CblasRowMajor,CblasNoTrans,CblasTrans,n,n,64,0.125f,
                    q.data()+h,256,k.data()+h,256,0,scores.data(),n);
#else
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
            float dot = 0;
            for (int d = h; d < h+64; d++) dot += q[i*256+d]*k[j*256+d];
            scores[i*n+j] = dot * 0.125f;
        }
#endif
        for (int i = 0; i < n; i++) {
            float *row = &scores[i*n], maximum = *std::max_element(row,row+n), sum = 0;
            for (int j = 0; j < n; j++) sum += (row[j] = std::exp(row[j]-maximum));
            for (int j = 0; j < n; j++) row[j] /= sum;
        }
#ifdef __APPLE__
        cblas_sgemm(CblasRowMajor,CblasNoTrans,CblasNoTrans,n,64,n,1,
                    scores.data(),n,v.data()+h,256,0,y.data()+h,256);
#else
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++)
            for (int d = h; d < h+64; d++) y[i*256+d] += scores[i*n+j]*v[j*256+d];
#endif
    }
    return p.conv(y,256,256);
}

inline void block(Pack &p, Matrix &x, int speaker = -1) {
    auto mod = p.get(1536);
    if (speaker >= 0) {
        auto unconditioned = p.get(1536);
        if (speaker == 1) mod = unconditioned;
    }
    for (int pass = 0; pass < 2; pass++, mod += 768) {
        auto a = x;
        normalize(a,256,mod+256,mod,1e-5f,true);
        if (pass == 0) a = attention(p,a);
        else {
            a = p.conv(a,256,1024,3);
            silu(a);
            a = p.conv(a,1024,256,3);
        }
        for (size_t i = 0; i < x.size(); i++) x[i] += mod[512+i%256]*a[i];
    }
}

inline Matrix encode(Pack &p, const std::u16string &text, float durationScale) {
    auto vocab = p.take<char16_t>(98);
    auto embedding = p.get(98*256);
    Matrix x;
    auto append = [&](int id) { x.insert(x.end(),embedding+256*id,embedding+256*(id+1)); };
    append(0);
    for (char16_t ch : text) {
        auto id = std::find(vocab+1,vocab+98,ch) - vocab;
        if (id == 98) continue;
        append(int(id));
        append(0);
    }
    if (x.size() <= 256 || x.size() > 129*256) throw TooLong();
    for (int i = 0; i < 3; i++) block(p,x);
    auto mu = p.conv(x,256,128);
    auto cond = p.get(256);
    for (size_t i = 0; i < x.size(); i++) x[i] += cond[i%256];
    for (int i = 0; i < 2; i++) {
        x = p.conv(x,i == 0 ? 256 : 1024,1024,3);
        for (auto &v : x) v = std::max(v,0.f);
        auto scale = p.get(1024);
        normalize(x,1024,scale,p.get(1024));
    }
    auto durations = p.conv(x,1024,1);
    Matrix expanded;
    float target = 0;
    for (size_t i = 0; i < durations.size(); i++) {
        float count = std::ceil(std::exp(durations[i]));
        if (!(count >= 1 && count <= 384)) throw TooLong();
        // Mac comparison only. Round the cumulative timeline to avoid
        // per-token rounding drift. Always keep a frame for every token.
        if (durationScale != 1.f) {
            target += count * durationScale;
            count = std::max(1.f, std::round(target) - float(expanded.size()/128));
        }
        if (expanded.size()/128 + count > 384) throw TooLong();
        for (int j = 0; j < int(count); j++) expanded.insert(expanded.end(),&mu[i*128],&mu[i*128]+128);
    }
    return expanded;
}

inline Matrix condition(Pack p, Matrix x) {
    x = p.conv(x,128,1024,3);
    silu(x);
    x = p.conv(x,1024,1024,3);
    silu(x);
    return p.conv(x,1024,256,3);
}

inline Matrix estimate(Pack &p, const Matrix &noise, const Matrix &cond, int step, int speaker) {
    int frames = int(noise.size())/128;
    auto x = p.conv(join(noise,cond,frames),384,256);
    Pack skip = p;
    p.take<_Float16>(3*(512*256*3+2*256));
    Matrix history[3];
    for (int i = 0; i < 6; i++) {
        if (i < 3) history[i] = x;
        else x = skip.conv(join(x,history[5-i],frames),512,256,3);
        auto film = p.get(8*512)+step*512;
        for (size_t j = 0; j < x.size(); j++) x[j] = x[j]*film[j%256]+film[256+j%256];
        block(p,x,speaker);
    }
    return p.conv(x,256,128);
}

inline Matrix decode(Pack &p, const Matrix &mu, int stride) {
    auto fake = p.get(128);
    Matrix blank(mu.size());
    for (size_t i = 0; i < blank.size(); i++) blank[i] = fake[i%128];
    auto real = condition(p,mu);
    auto other = condition(p,std::move(blank));
    p.take<_Float16>(3*(128*1024+1024*1024+1024*256)+2*(1024+1024+256));
    auto start = p.p;
    std::mt19937 rng(123);
    std::normal_distribution<float> gaussian;
    Matrix x(mu.size());
    for (auto &v : x) v = gaussian(rng);
    for (int i = 0; i < 8; i += stride) {
        p.p = start;
        auto y = estimate(p,x,real,i,0);
        p.p = start;
        auto z = estimate(p,x,other,i,1);
        for (size_t j = 0; j < x.size(); j++) x[j] += (3*y[j]-2*z[j])*(stride/8.f);
    }
    return x;
}

// Inverse FFT with the same Hann window, overlap and edge trim as Vocos.
inline Matrix waveform(const Matrix &spec) {
    using Complex = std::complex<float>;
    constexpr int N = 2048, hop = 512;
    const int frames = int(spec.size()) / 2050;
    Matrix out(frames*hop), divisor(out.size()), window(N);
    std::vector<Complex> wave(N), roots(N/2);
    for (int j = 0; j < N; j++) {
        float angle = 6.28318530718f*j/N;
        window[j] = 0.5f-0.5f*std::cos(angle);
        if (j < N/2) roots[j] = std::polar(1.f,angle);
    }
    for (int frame = 0; frame < frames; frame++) {
        auto row = &spec[2050*frame];
        for (int j = 0; j <= N/2; j++) {
            wave[j] = std::polar(std::min(std::exp(row[j]),100.f),row[j+1025]);
            if (j > 0 && j < N/2) wave[N-j] = std::conj(wave[j]);
        }
        for (int i = 1, j = 0; i < N; i++) {
            int bit = N/2;
            for (; j & bit; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) std::swap(wave[i], wave[j]);
        }
        for (int n = 2; n <= N; n *= 2) {
            for (int i = 0; i < N; i += n) for (int j = 0; j < n/2; j++) {
                auto v = wave[i+j+n/2] * roots[j*(N/n)];
                wave[i+j+n/2] = wave[i+j]-v;
                wave[i+j] += v;
            }
        }
        for (int i = 0; i < N; i++) {
            int j = frame*hop+i-768;
            if (j < 0 || j >= int(out.size())) continue;
            out[j] += wave[i].real()*window[i]/N;
            divisor[j] += window[i]*window[i];
        }
    }
    for (size_t i = 0; i < out.size(); i++) out[i] /= divisor[i];
    return out;
}

inline Matrix vocode(Pack &p, const Matrix &mel) {
    auto x = p.conv(mel,128,512,7);
    auto scale = p.get(512);
    normalize(x,512,scale,p.get(512),1e-6f);
    for (int i = 0; i < 8; i++) {
        auto weight = p.get(7*512), bias = p.get(512);
        auto gain = p.get(512), shift = p.get(512), gamma = p.get(512);
        Matrix y(x.size());
        for (int j = 0; j < int(x.size()); j += 512) {
            std::copy_n(bias,512,&y[j]);
            for (int k = 0; k < 7; k++) {
                int from = j+(k-3)*512;
                if (from < 0 || from >= int(x.size())) continue;
                for (int d = 0; d < 512; d++) y[j+d] += x[from+d]*weight[k*512+d];
            }
        }
        normalize(y,512,gain,shift,1e-6f);
        y = p.conv(y,512,1536);
        for (auto &v : y) v *= 0.5f*(1+std::erf(v*0.70710678f));
        y = p.conv(y,1536,512);
        for (size_t j = 0; j < x.size(); j++) x[j] += y[j]*gamma[j%512];
    }
    scale = p.get(512);
    normalize(x,512,scale,p.get(512),1e-6f);
    auto spec = p.conv(x,512,2050);
    if (p.p != p.end) throw std::runtime_error("Voice version mismatch");
    return waveform(spec);
}

inline std::vector<int16_t> render(const uint8_t *data, size_t size, const std::u16string &text,
                                   const Stop &stop, int stride = 1, float durationScale = 1.f) {
    if (!data || size != 81095380 || std::memcmp(data,"MBT1",4)) throw std::runtime_error("Missing voice");
    Pack pack{data+4,data+size,stop};
    auto mu = encode(pack,text,durationScale);
    auto mel = decode(pack,mu,stride);
    auto samples = vocode(pack,mel);
    float peak = 0;
    for (float v : samples) {
        if (!std::isfinite(v)) throw std::runtime_error("Invalid speech");
        peak = std::max(peak,std::abs(v));
    }
    if (peak < 0.001f) throw std::runtime_error("No speech");
    std::vector<int16_t> pcm(samples.size());
    for (size_t i = 0; i < pcm.size(); i++) pcm[i] = int16_t(samples[i]*(30000.f/peak));
    return pcm;
}
}
