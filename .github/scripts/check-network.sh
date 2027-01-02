#!/usr/bin/env bash
# Stops if anything in the APK but the update check can open a connection, libraries included.
set -euo pipefail
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
unzip -q "$1" 'classes*.dex' -d "$dir"
"$ANDROID_HOME/build-tools/36.0.0/dexdump" -d "$dir"/classes*.dex | awk '
  /^  Class descriptor/ { class = $4; gsub("\047", "", class); classes++ }
  /L(java\/net\/(URL;\.open|HttpURLConnection;|Socket|ServerSocket|Datagram|MulticastSocket|InetAddress;)|javax\/net\/|java\/nio\/channels\/(Socket|Datagram|ServerSocket|AsynchronousSocket)Channel|android\/net\/http\/|android\/net\/LocalSocket|android\/net\/DnsResolver|android\/webkit\/WebView|android\/app\/DownloadManager|okhttp)/ { uses[class] = 1 }
  END {
    if (classes < 1000) { print "::error::Only " classes + 0 " classes could be read."; exit 1 }
    for (c in uses) if (c ~ /^Lcom\/anuj\/notifguard\/service\/GitHubUpdates[$;]/) ours = 1; else { print "::error::" c " can open a connection."; bad = 1 }
    if (!ours) { print "::error::The update check was not found, so this looked at the wrong thing."; exit 1 }
    exit bad
  }'
echo "Only the update check can open a connection."
