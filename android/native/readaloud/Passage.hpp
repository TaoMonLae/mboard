#pragma once
#include "Voice.hpp"

namespace readaloud {
// Offsets refer to the original UTF-16 string, never to a normalized copy.
// Prefer a sentence, then whitespace. Retry very slow passages on a shorter
// spelling boundary if the duration model predicts more than 384 frames.
inline bool base(char16_t c) { return (c >= 0x1000 && c <= 0x102a) || c == 0x103f; }

inline bool boundary(const std::u16string &s, size_t i) {
    if (i == s.size()) return true;
    if (s[i-1] == 0x1039 || (s[i] >= 0x102b && s[i] <= 0x103e)) return false;
    size_t next = i+1;
    if (s[next] == 0x1037) next++;
    return !base(s[i]) || next >= s.size() || s[next] != 0x103a || s[next+1] == 0x1039;
}

inline std::vector<int16_t> next(const uint8_t *data, size_t size, const std::u16string &input,
                                 size_t &offset, const Stop &stop, int stride = 1, float durationScale = 1.f) {
    if (!data || size != 81095380 || input.size() > 32768) throw std::runtime_error("Invalid input");
    auto vocab = reinterpret_cast<const char16_t *>(data+4);
    size_t limit = 40;
    while (offset < input.size()) {
        std::u16string text;
        size_t cut = offset, space = offset, spaceLength = 0, length = 0;
        bool spoken = false, sentence = false;
        for (size_t i = offset; i < input.size() && text.size() < limit; i++) {
            char16_t c = input[i];
            if (c >= u'0' && c <= u'9') c += 0x1040-u'0';
            if (c == u'\n' || c == u'\r') c = u'။';
            if (std::find(vocab+1,vocab+98,c) == vocab+98) c = u' ';
            bool word = base(c) || (c >= 0x1040 && c <= 0x1049);
            if (word) spoken = true;
            if (spoken && (c != u' ' || text.back() != u' ')) text += c;
            if (!boundary(input,i+1)) continue;
            cut = i+1;
            length = text.size();
            if (c == u' ' || c == u'၊') { space = cut; spaceLength = length; }
            if (spoken && (c == u'။' || c == u'!' || c == u'?' || c == u'.')) {
                sentence = true;
                break;
            }
        }
        if (!spoken) { offset = input.size(); break; }
        if (!sentence && cut < input.size() && spaceLength >= limit/2) {
            cut = space;
            length = spaceLength;
        }
        if (!length || cut <= offset) throw TooLong();
        text.resize(length);
        while (text.back() == u' ') text.pop_back();
        if (text.back() != u'။' && !sentence) text += u'။';
        try {
            auto pcm = render(data,size,text,stop,stride,durationScale);
            offset = cut;
            return pcm;
        } catch (TooLong &) {
            if (limit <= 5) throw;
            limit = std::min(length,limit)*2/3;
        }
    }
    return {};
}
}
