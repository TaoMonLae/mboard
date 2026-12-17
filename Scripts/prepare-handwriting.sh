#!/bin/bash
# Prepare Google's static SDK for device builds. No language models are bundled.
set -euo pipefail
cd "$(dirname "$0")/../Handwriting"
export COCOAPODS_DISABLE_STATS=true
pod install --deployment
xcodebuild -project Pods/Pods.xcodeproj -target Pods-MBoardInk -sdk iphoneos \
  -configuration Release -jobs 3 SYMROOT="$PWD/Assets" OBJROOT="$PWD/Assets/Intermediates" \
  IPHONEOS_DEPLOYMENT_TARGET=16.0 APPLICATION_EXTENSION_API_ONLY=YES CODE_SIGNING_ALLOWED=NO build
