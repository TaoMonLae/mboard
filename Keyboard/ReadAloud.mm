#import "ReadAloud.h"
#include <os/proc.h>
#include <malloc/malloc.h>
#include "../android/native/readaloud/Passage.hpp"

@implementation BurmeseVoice
+ (NSData *)render:(NSString *)text offset:(NSUInteger *)offset stopped:(BOOL (^)(void))stopped memory:(BOOL *)memory {
    @autoreleasepool {
        auto low = [memory](size_t mib) {
#if !TARGET_OS_SIMULATOR
            if (os_proc_available_memory() < mib * 1024 * 1024) {
                *memory = YES;
                return true;
            }
#endif
            return false;
        };
        malloc_zone_pressure_relief(nullptr, 0);
        if (stopped() || low(19)) return nil;
        NSURL *url = [NSBundle.mainBundle URLForResource:@"Burmese" withExtension:@"mbt"];
        if (!url) return nil;
        NSData *pack = [NSData dataWithContentsOfURL:url options:NSDataReadingMappedAlways error:nil];
        try {
            std::u16string input(text.length,0);
            [text getCharacters:(unichar *)input.data() range:NSMakeRange(0,text.length)];
            size_t start = *offset;
            auto pcm = readaloud::next((const uint8_t *)pack.bytes,pack.length,input,start,
                                      [&] { return stopped() || low(8); });
            *offset = start;
            if (pcm.empty()) return [NSData data];
            // Mono signed 16-bit PCM in a small in-memory WAV for AVAudioPlayer.
            uint32_t bytes = uint32_t(pcm.size()*2);
            uint32_t header[] = {0x46464952,36+bytes,0x45564157,0x20746d66,16,0x10001,
                                 44100,88200,0x100002,0x61746164,bytes};
            NSMutableData *wav = [NSMutableData dataWithBytes:header length:sizeof(header)];
            [wav appendBytes:pcm.data() length:bytes];
            return wav;
        } catch (...) { return nil; }
    }
}
@end
