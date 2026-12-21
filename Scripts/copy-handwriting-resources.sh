#!/bin/bash
set -euo pipefail
[[ $PLATFORM_NAME == iphoneos ]] || exit 0
if [[ ! -f "$INK_LIBS/MLKitDigitalInkRecognition/MLKitDigitalInkRecognition_resource.bundle/manifest.json" ]]; then
    echo 'error: Run Scripts/prepare-handwriting.sh before building for iOS devices.'
    exit 1
fi
out="$TARGET_BUILD_DIR/$UNLOCALIZED_RESOURCES_FOLDER_PATH"
mkdir -p "$out"
# The SDK may look up its manifest using either the main or class bundle.
if [[ "$WRAPPER_EXTENSION" == framework ]]; then
    resource=MLKitDigitalInkRecognition_resource.bundle
    ditto "$INK_LIBS/MLKitDigitalInkRecognition/$resource" "$out/$resource"
    exit 0
fi
if [[ "$WRAPPER_EXTENSION" == appex ]]; then
    cp "$INK_ROOT/Pods/Target Support Files/Pods-MBoardInk/Pods-MBoardInk-acknowledgements.markdown" "$out/Handwriting-Notices.txt"
fi
for bundle in "$INK_LIBS"/*/*.bundle; do
    ditto "$bundle" "$out/$(basename "$bundle")"
done
for sdk in MLKitCommon MLKitDigitalInkRecognition MLKitMDD; do
    manifest="$INK_ROOT/Pods/$sdk/Frameworks/$sdk.framework/PrivacyInfo.xcprivacy"
    if [[ -f "$manifest" ]]; then
        mkdir -p "$out/${sdk}_Privacy.bundle"
        cp "$manifest" "$out/${sdk}_Privacy.bundle/"
    fi
done
