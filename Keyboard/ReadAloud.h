#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN
@interface BurmeseVoice : NSObject
+ (nullable NSData *)render:(NSString *)text
                     offset:(NSUInteger *)offset
                    stopped:(BOOL (^)(void))stopped
                     memory:(BOOL *)memory;
@end
NS_ASSUME_NONNULL_END
