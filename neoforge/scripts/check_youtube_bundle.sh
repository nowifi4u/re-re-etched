#!/bin/sh
# Defaults to the Linux server. Pass a local client JAR to check the current platform.
set -eu
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
base=neoforge/src/main/java/gg/moonflower/etched/common/youtube
javac -encoding UTF-8 -d "$work" "$base/YouTubeLink.java" "$base/YouTubeTools.java" \
  "$base/YouTubeBundle.java" "$base/YouTubeSettings.java" neoforge/scripts/YouTubeBundleCheck.java
if [ "$#" -eq 0 ]; then set -- neoforge/build/youtube/*-youtube-server-linux-x64.jar; fi
test "$#" -eq 1
java -cp "$work:$1" gg.moonflower.etched.common.youtube.YouTubeBundleCheck "$work"
