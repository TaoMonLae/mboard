#pragma once
#include "math.hpp"
#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>
#include <stdexcept>
#include <string>

namespace mboard {

inline void require(bool ok) {
    if (!ok) throw std::runtime_error("Invalid translation model");
}

struct Weights {
    struct Slot { const char *name; int rows; int cols; size_t offset; };
    static constexpr size_t bytes = 421812880;
    const unsigned char *data;

    explicit Weights(const std::string &path) {
        const int fd = ::open(path.c_str(), O_RDONLY | O_CLOEXEC | O_NOFOLLOW);
        require(fd >= 0);
        struct stat st {};
        void *mapped = MAP_FAILED;
        if (fstat(fd, &st) == 0 && S_ISREG(st.st_mode) && st.st_size == bytes)
            mapped = mmap(nullptr, bytes, PROT_READ, MAP_PRIVATE, fd, 0);
        close(fd);
        require(mapped != MAP_FAILED);
        data = static_cast<const unsigned char *>(mapped);
        uint64_t header = 0;
        std::memcpy(&header, data, sizeof(header));
        if (header != 18056) {
            munmap(mapped, bytes);
            throw std::runtime_error("Model header mismatch");
        }
    }
    ~Weights() { munmap(const_cast<unsigned char *>(data), bytes); }
    Weights(const Weights &) = delete;
    Weights &operator=(const Weights &) = delete;

    // The private pack was SHA-256 verified before creating this mapping.
    // Never accept offsets, shapes or strides from a document at runtime.
    Weight get(const std::string &name, int rows, int cols = 0) const {
        static const Slot slots[] = {
#include "layout.inc"
        };
        for (const auto &s : slots) {
            if (s.name != name) continue;
            require(s.rows == rows && s.cols == cols && rows > 0 && cols >= 0);
            const size_t n = 2ULL * rows * std::max(1, cols);
            require(s.offset % 2 == 0 && s.offset >= 18064 &&
                    s.offset < bytes && n <= bytes - s.offset);
            return reinterpret_cast<Weight>(data + s.offset);
        }
        throw std::runtime_error("Tensor is missing");
    }
};
}  // namespace mboard
