#!/bin/bash
set -eu
cd "$(dirname "$0")"
mkdir -p .build
xcrun clang++ -std=c++17 -O3 -fobjc-arc -ffp-contract=fast -DACCELERATE_NEW_LAPACK \
  -I../android/native/readaloud -framework Accelerate -framework Foundation Voice.mm -o .build/voice
