#!/bin/bash
set -eu
cd "$(dirname "$0")"
bash build-voice.sh
app="MBoard Voice Lab.app"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources"
cat > "$app/Contents/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>CFBundleIconFile</key><string>Lab.icns</string>
<key>CFBundleName</key><string>MBoard Voice Lab</string>
<key>CFBundleIdentifier</key><string>com.eimg.mboard.voicelab</string>
<key>CFBundleExecutable</key><string>VoiceLab</string>
<key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleVersion</key><string>1</string>
<key>CFBundleShortVersionString</key><string>1.0</string>
<key>LSMinimumSystemVersion</key><string>14.0</string>
<key>NSHighResolutionCapable</key><true/>
</dict></plist>
PLIST
xcrun swift -module-cache-path .build/ModuleCache Icon.swift
iconutil -c icns .build/Lab.iconset -o "$app/Contents/Resources/Lab.icns"
xcrun swiftc -module-cache-path .build/ModuleCache -O -parse-as-library -swift-version 5 -target arm64-apple-macos14.0 Studio.swift VoiceLab.swift -o "$app/Contents/MacOS/VoiceLab"
codesign --force --sign - "$app"
