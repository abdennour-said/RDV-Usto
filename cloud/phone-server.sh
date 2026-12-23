#!/bin/bash
# The phone version's server, always running in the background on this Mac (starts by itself at login,
# restarts if it stops). With the Tailscale tunnel, your phone reaches it at a fixed https address.
#
#   bash cloud/phone-server.sh on       start it now and at every login
#   bash cloud/phone-server.sh off      stop it and remove it
#   bash cloud/phone-server.sh status   is it running?
set -e
LABEL="dz.usto.rdv.phone"
PLIST="$HOME/Library/LaunchAgents/$LABEL.plist"
LOG="$HOME/.rdv-usto/phone-server.log"
APP="/Applications/RDV USTO.app"
PROJECT="$(cd "$(dirname "$0")/.." && pwd)"

program() {
  # the installed app if it has the phone server, else the project's build (NetBeans)
  if [ -d "$APP" ] && unzip -l "$APP"/Contents/app/rdv-usto-*.jar 2>/dev/null | grep -q "web/WebServer.class"; then
    echo "<string>$APP/Contents/MacOS/RDV USTO</string><string>--web</string>"
  elif [ -d "$PROJECT/target/classes/web" ]; then
    echo "<string>$(/usr/libexec/java_home)/bin/java</string><string>-Djava.awt.headless=true</string><string>-cp</string><string>$PROJECT/target/classes:$PROJECT/target/libs/*</string><string>web.WebServer</string>"
  else
    echo "No phone server found: build the app first (installer/build-mac.sh)." >&2; exit 1
  fi
}

case "$1" in
  on)
    mkdir -p "$HOME/Library/LaunchAgents" "$HOME/.rdv-usto"
    cat > "$PLIST" <<PLISTEOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key><string>$LABEL</string>
  <key>ProgramArguments</key><array>$(program)</array>
  <key>WorkingDirectory</key><string>$HOME</string>
  <key>RunAtLoad</key><true/>
  <key>KeepAlive</key><true/>
  <key>ThrottleInterval</key><integer>30</integer>
  <key>StandardOutPath</key><string>$LOG</string>
  <key>StandardErrorPath</key><string>$LOG</string>
</dict>
</plist>
PLISTEOF
    launchctl bootout "gui/$(id -u)/$LABEL" 2>/dev/null || true
    # macOS stops the old copy in the background: wait until it is gone, else "Bootstrap failed: 5"
    for _ in 1 2 3 4 5 6 7 8 9 10; do
        launchctl print "gui/$(id -u)/$LABEL" >/dev/null 2>&1 || break
        sleep 1
    done
    launchctl bootstrap "gui/$(id -u)" "$PLIST" || { sleep 2; launchctl bootstrap "gui/$(id -u)" "$PLIST"; }
    sleep 3
    "$0" status
    ;;
  off)
    launchctl bootout "gui/$(id -u)/$LABEL" 2>/dev/null || true
    rm -f "$PLIST"
    echo "The phone server is stopped and will not start at login any more."
    ;;
  status)
    if curl -s -o /dev/null --max-time 3 http://localhost:8765/; then
      echo "The phone server is running (http://localhost:8765)."
    else
      echo "The phone server is NOT running. Last lines of $LOG:"
      tail -5 "$LOG" 2>/dev/null || echo "  (no log yet)"
    fi
    ;;
  *)
    echo "Use: bash cloud/phone-server.sh on | off | status"
    ;;
esac
