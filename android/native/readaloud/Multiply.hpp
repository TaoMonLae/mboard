#pragma once
#include <thread>
#include <condition_variable>
#include <mutex>
#ifdef __aarch64__
#include <arm_neon.h>
#endif

namespace readaloud {
// Three workers plus the synthesis thread. All workers exit with the render.
class Workers {
    std::mutex lock;
    std::condition_variable ready, done;
    unsigned generation = 0;
    int remaining = 0;
    bool quit = false;
    std::function<void(int)> run;
    std::vector<std::thread> threads;
    void worker(int index) {
        std::unique_lock<std::mutex> guard(lock);
        unsigned seen = 0;
        for (;;) {
            ready.wait(guard,[&]{ return quit || seen != generation; });
            if (quit) return;
            seen = generation;
            guard.unlock();
            run(index);
            guard.lock();
            if (--remaining == 0) done.notify_one();
        }
    }
    void finish() {
        { std::lock_guard<std::mutex> guard(lock); quit = true; }
        ready.notify_all();
        for (auto &thread : threads) thread.join();
    }
public:
    Workers() {
        try {
            for (int i = 1; i < 4; i++) threads.emplace_back([this,i]{worker(i);});
        } catch (...) { finish(); throw; }
    }
    ~Workers() { finish(); }
    void parallel(std::function<void(int)> task) {
        std::unique_lock<std::mutex> guard(lock);
        run = std::move(task);
        remaining = 3;
        generation++;
        ready.notify_all();
        guard.unlock();
        run(0);
        guard.lock();
        done.wait(guard,[&]{ return remaining == 0; });
    }
};
inline thread_local Workers *pool = nullptr;

inline void multiply(const float *a, const _Float16 *b, float *c, int rows, int in, int out) {
    auto task = [&](int index) {
        int first = index*rows/4, last = (index+1)*rows/4;
        for (int k = 0; k < in; k += 128) {
            int end = std::min(in,k+128);
            int j = 0;
#ifdef __aarch64__
            for (; j+12 <= out; j += 12) {
                // Reuse a contiguous projection tile for six frames per register block.
                float32x4_t tile[128][3];
                for (int l = k; l < end; l++) {
                    for (int t = 0; t < 3; t++) {
                        auto half = vld1_f16((const float16_t *)(b+l*out+j+t*4));
                        tile[l-k][t] = vcvt_f32_f16(half);
                    }
                }
                for (int i = first; i < last; i += 6) {
                    int n = std::min(6,last-i);
                    float32x4_t v[6][3] = {};
                    for (int r = 0; r < n; r++)
                        for (int t = 0; t < 3; t++) v[r][t] = vld1q_f32(c+(i+r)*out+j+t*4);
                    for (int l = k; l < end; l++) {
#pragma clang loop unroll(full)
                        for (int r = 0; r < 6; r++) {
                            float f = a[(i+std::min(r,n-1))*in+l];
                            for (int t = 0; t < 3; t++) v[r][t] = vfmaq_n_f32(v[r][t],tile[l-k][t],f);
                        }
                    }
                    for (int r = 0; r < n; r++)
                        for (int t = 0; t < 3; t++) vst1q_f32(c+(i+r)*out+j+t*4,v[r][t]);
                }
            }
#endif
            for (int i = first; i < last; i++)
                for (int l = k; l < end; l++)
                    for (int t = j; t < out; t++) c[i*out+t] += a[i*in+l]*float(b[l*out+t]);
        }
    };
    pool->parallel(task);
}
}
