// Link the device-only SDK into one app-extension-safe framework. The simulator
// builds a stub so both clients have the same dependency graph on all platforms.
#import <TargetConditionals.h>
#if !TARGET_OS_SIMULATOR
@import MLKitCommon;
@import MLKitDigitalInkRecognition;
#endif
