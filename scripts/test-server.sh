#!/usr/bin/env bash
# Throwaway local Paper 26.3 + Geyser + Floodgate server for testing the plugin.
# Builds the plugin, copies the jar in, and starts (or restarts) the container.
#
#   scripts/test-server.sh          build + start
#   scripts/test-server.sh stop     stop and remove the container (world in run/ is kept)
#   scripts/test-server.sh wipe     stop and delete the whole test world in run/
#   scripts/test-server.sh console  send a console command, e.g.: scripts/test-server.sh console bvs info
#
# Needs Podman (or Docker with `alias podman=docker`) and a JDK 25 or newer.
# RCON gets a random password the image generates; `console` uses it from inside the container.
# Java: connect to localhost:25565.  Bedrock (iPad/phone on the LAN): this machine's address, port 19132.
set -euo pipefail
cd "$(dirname "$0")/.."
NAME=bvs-test
DATA="$PWD/run/data"

case "${1:-start}" in
  stop) podman rm -f "$NAME" >/dev/null 2>&1 || true; echo "stopped"; exit 0 ;;
  wipe) podman rm -f "$NAME" >/dev/null 2>&1 || true; rm -rf run; echo "test world deleted"; exit 0 ;;
  console) shift; exec podman exec "$NAME" rcon-cli "$@" ;;
  start) ;;
  *) echo "usage: $0 [start|stop|wipe|console <command>]"; exit 2 ;;
esac

JV=$("${JAVA_HOME:+$JAVA_HOME/bin/}java" -XshowSettings:properties -version 2>&1 | sed -n 's/.*java.specification.version = //p')
if [ "${JV:-0}" -lt 25 ] 2>/dev/null; then
  echo "Building needs JDK 25 or newer; found Java ${JV:-none}. Set JAVA_HOME to a JDK 25+." >&2; exit 1
fi
./gradlew clean build -q
mkdir -p "$DATA/plugins"
rm -f "$DATA"/plugins/BucketsVSpoons-*.jar
cp build/libs/BucketsVSpoons-*.jar "$DATA/plugins/"

podman rm -f "$NAME" >/dev/null 2>&1 || true
podman run -d --name "$NAME" --userns=keep-id -e UID="$(id -u)" -e GID="$(id -g)" \
  -e EULA=true -e TYPE=PAPER -e VERSION=26.3 -e MEMORY=2G \
  -e ENABLE_RCON=true \
  -e OPS="${BVS_OPS:-}" \
  -e PLUGINS="https://download.geysermc.org/v2/projects/geyser/versions/latest/builds/latest/downloads/spigot
https://download.geysermc.org/v2/projects/floodgate/versions/latest/builds/latest/downloads/spigot" \
  -p 25565:25565 -p 19132:19132/udp -p 19132:19132/tcp \
  -v "$DATA:/data:Z" docker.io/itzg/minecraft-server:latest >/dev/null

echo "starting... (follow with: podman logs -f $NAME)"
timeout 300 bash -c "until podman exec $NAME rcon-cli list >/dev/null 2>&1; do sleep 3; done"
echo "ready. Op yourself with: $0 console op <your name>"
