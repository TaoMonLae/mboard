#import <Foundation/Foundation.h>
#import <sys/resource.h>
#include <chrono>
#include <cstdio>
#include "Passage.hpp"

int main(int argc, char **argv) {
    @autoreleasepool {
        if (argc != 4) return 1;
        NSData *raw = [NSFileHandle.fileHandleWithStandardInput readDataToEndOfFile];
        NSString *sentence = [[NSString alloc] initWithData:raw encoding:NSUTF8StringEncoding];
        if (!sentence.length || sentence.length > 2048) return 1;
        std::u16string input(sentence.length,0);
        [sentence getCharacters:(unichar *)input.data() range:NSMakeRange(0,sentence.length)];
        NSData *pack = [NSData dataWithContentsOfFile:@(argv[1]) options:NSDataReadingMappedAlways error:nil];
        if (!pack) { fprintf(stderr,"Missing MBoard voice pack.\n"); return 1; }
        const float scale = std::strtof(argv[3],nullptr);
        if (!(scale >= 0.65f && scale <= 1.25f)) return 1;
        using clock = std::chrono::steady_clock;
        auto start = clock::now();
        size_t pos = 0;
        NSMutableData *out = [NSMutableData dataWithLength:44];
        try {
            while (pos < input.size()) {
                auto pcm = readaloud::next((const uint8_t*)pack.bytes,pack.length,input,pos,[]{return false;},1,scale);
                if (pcm.empty()) break;
                [out appendBytes:pcm.data() length:pcm.size()*2];
            }
        } catch (...) { fprintf(stderr,"Could not render this passage. Try shorter sentences.\n"); return 1; }
        double seconds = std::chrono::duration<double>(clock::now()-start).count();
        uint32_t bytes = uint32_t(out.length - 44);
        if (!bytes) { fprintf(stderr,"Please include Burmese text.\n"); return 1; }
        uint32_t header[] = {0x46464952,36+bytes,0x45564157,0x20746d66,16,0x10001,
                             44100,88200,0x100002,0x61746164,bytes};
        std::memcpy(out.mutableBytes,header,sizeof(header));
        if (![out writeToFile:@(argv[2]) atomically:YES]) return 1;
        rusage usage{};
        getrusage(RUSAGE_SELF,&usage);
        printf("{\"synthesis\":%.6f,\"peak\":%ld}\n",seconds,usage.ru_maxrss);
    }
}
