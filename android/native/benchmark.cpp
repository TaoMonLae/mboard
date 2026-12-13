// Host-only regression and timings. All text below is synthetic test input.
#include "network.hpp"
#include <chrono>
#include <iostream>
#include <sys/resource.h>

using namespace mboard;
using Clock = std::chrono::steady_clock;
static double ms(Clock::time_point t) {
    return std::chrono::duration<double, std::milli>(Clock::now() - t).count();
}

static void projections() {
    const int in = 768, out = 5;
    Floats x(in * 4);
    std::vector<uint16_t> weights(out * in);
    for (size_t i = 0; i < x.size(); ++i) x[i] = float(int(i % 83) - 41) / 512.f;
    for (size_t i = 0; i < weights.size(); ++i) weights[i] = 0x3e80 + i % 330;
    Floats y(out * 4);
    projectBlock<4>(x.data(), weights.data(), y.data(), out, in);
    for (size_t r = 0; r < 4; ++r) {
        Floats decode(out);
        projectBlock<1>(x.data() + r * in, weights.data(), decode.data(), out, in);
        for (int j = 0; j < out; ++j) {
            double sum = 0;
            for (int k = 0; k < in; ++k) sum += double(x[r * in + k]) * toFloat(weights[j * in + k]);
            require(std::abs(sum - y[r * out + j]) < 1.e-4 && std::abs(sum - decode[j]) < 1.e-4);
        }
    }
}

int main(int argc, char **argv) {
    if (argc != 2) return 2;
    try {
        projections();
        auto start = Clock::now();
        Network decoder(argv[1]);
        std::cout << "Model open " << ms(start) << " ms\n";
        const auto never = [] { return false; };
        bool rejected = false;
        try { decoder.encode(std::string("a\0b", 3)); }
        catch (const std::exception &) { rejected = true; }
        require(rejected);
        std::string many;
        for (int i = 0; i < 150; ++i) many += " a";
        rejected = false;
        try { decoder.translate(many, burmese, never); }
        catch (const std::exception &) { rejected = true; }
        require(rejected && decoder.encode(many).size() > 128);
        int passes = 0;
        auto stopped = decoder.translate("Hello", burmese, [&] { return ++passes > 4; });
        require(stopped.empty());
        int mismatch = 0, mixed = 0;
        int correctMy = 0, correctEn = 0;
        std::string first;
        for (auto test : {std::make_pair("မင်္ဂလာပါ", english),
                          std::make_pair("Hello", burmese),
                          std::make_pair("Hello.", burmese),
                          std::make_pair("Hello!", burmese),
                          std::make_pair("Hello, how are you?", burmese),
                          std::make_pair("Good morning", burmese),
                          std::make_pair("Good morning.", burmese),
                          std::make_pair("How are you?", burmese),
                          std::make_pair("Welcome", burmese),
                          std::make_pair("ကျေးဇူးတင်ပါတယ်။", english),
                          std::make_pair("Thank you.", burmese),
                          std::make_pair("ဒီနေ့ မိုးရွာနေတယ်။", english),
                          std::make_pair("I am going to school tomorrow.", burmese),
                          std::make_pair("မင်္ဂလာပါ", english)}) {
            start = Clock::now();
            auto result = decoder.translate(test.first, test.second, never);
            double duration = ms(start);
            bool my = result.find("\xe1\x80") != std::string::npos || result.find("\xe1\x81") != std::string::npos;
            require(!result.empty());
            if (my != (test.second == burmese)) {
                ++mismatch;
                if (result != test.first) ++mixed;
            } else if (my) ++correctMy;
            else ++correctEn;
            std::cout << test.first << " -> " << result << " [" << duration << " ms]" << std::endl;
            if (std::string(test.first) == "မင်္ဂလာပါ") {
                if (first.empty()) first = result;
                else require(first == result);
            }
        }
        rusage stats {};
        getrusage(RUSAGE_SELF, &stats);
        std::cout << "Peak RSS " << stats.ru_maxrss << " KiB (includes mapped model)\n";
        std::cout << "Target script matches, to Burmese " << correctMy << ", to English " << correctEn
                  << ", script misses " << mismatch << " (exact echoes " << mismatch - mixed << ")\n";
        // Keep echo-prone greetings visible in the report. Require real sentence
        // coverage in both directions as well as repeatable nonempty decoding.
        require(correctMy >= 5 && correctEn >= 3);
        std::cout << "Projection parity, cancellation, limits, repeat, both scripts PASS\n";
        return 0;
    } catch (const std::exception &e) {
        std::cerr << "Benchmark failed: " << e.what() << std::endl;
        return 1;
    }
}
