#!/bin/bash
set -eu
cd "$(dirname "$0")"
xcrun swiftc -module-cache-path .build/ModuleCache -D VOICE_LAB_TEST -parse-as-library -swift-version 5 -target arm64-apple-macos14.0 Studio.swift VoiceLab.swift TestLab.swift -o .build/test-lab
.build/test-lab "$@"
