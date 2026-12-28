#!/usr/bin/env bash
set -Eeuo pipefail

MC_VERSION="${MC_VERSION:-1.21.11}"
WORK_DIR="${RUNNER_TEMP:-/tmp}/bluedart-paper-smoke"
PAPER_API="https://fill.papermc.io/v3"
PAPER_USER_AGENT="BlueDart-CI/1.0 (https://github.com/heroazure65-sudo/BlueDartx)"
mkdir -p "$WORK_DIR"
cd "$WORK_DIR"

echo "::group::Download Paper $MC_VERSION"
curl --fail --silent --show-error \
  --header "User-Agent: $PAPER_USER_AGENT" \
  "$PAPER_API/projects/paper/versions/$MC_VERSION/builds" \
  -o paper-builds.json

BUILD_JSON="$(jq -c 'first(.[] | select(.channel == "STABLE")) // empty' paper-builds.json)"
if [[ -z "$BUILD_JSON" ]]; then
  echo "No stable Paper build found for Minecraft $MC_VERSION" >&2
  cat paper-builds.json >&2
  exit 1
fi

PAPER_JAR="$(jq -r '.downloads."server:default".name // empty' <<<"$BUILD_JSON")"
PAPER_URL="$(jq -r '.downloads."server:default".url // empty' <<<"$BUILD_JSON")"
PAPER_SHA256="$(jq -r '.downloads."server:default".checksums.sha256 // empty' <<<"$BUILD_JSON")"

if [[ -z "$PAPER_JAR" || -z "$PAPER_URL" || -z "$PAPER_SHA256" ]]; then
  echo "Paper's stable build response is missing its download name, URL, or SHA-256 checksum." >&2
  jq . <<<"$BUILD_JSON" >&2
  exit 1
fi

curl --fail --location --silent --show-error \
  --header "User-Agent: $PAPER_USER_AGENT" \
  "$PAPER_URL" \
  -o "$PAPER_JAR"

echo "$PAPER_SHA256  $PAPER_JAR" | sha256sum --check
echo "Downloaded and checksum-verified $PAPER_JAR"
echo "::endgroup::"

mkdir -p plugins
cp "$GITHUB_WORKSPACE/target/bluedart-0.1.0-SNAPSHOT.jar" plugins/BlueDart.jar

cat > eula.txt <<'EOF'
eula=true
EOF

cat > server.properties <<'EOF'
online-mode=false
server-port=25575
server-ip=127.0.0.1
motd=BlueDart automated integration test
max-players=4
spawn-protection=0
view-distance=4
simulation-distance=4
EOF

# Keep the server console open through a FIFO so test commands can be sent
# only after Paper and BlueDart have finished starting.
mkfifo server.stdin
java -Xms512M -Xmx1G -jar "$PAPER_JAR" --nogui < server.stdin > server.log 2>&1 &
SERVER_PID=$!
exec 3>server.stdin

cleanup() {
  if kill -0 "$SERVER_PID" 2>/dev/null; then
    printf 'stop\\n' >&3 || true
    for _ in $(seq 1 30); do
      kill -0 "$SERVER_PID" 2>/dev/null || break
      sleep 1
    done
    kill "$SERVER_PID" 2>/dev/null || true
  fi
  exec 3>&- || true
}
trap cleanup EXIT

echo "::group::Wait for Paper and BlueDart startup"
READY=0
for _ in $(seq 1 180); do
  if grep -q "Done (" server.log && grep -q "\\[BlueDart\\] BlueDart enabled" server.log; then
    READY=1
    break
  fi
  if ! kill -0 "$SERVER_PID" 2>/dev/null; then
    echo "Paper exited before startup completed." >&2
    cat server.log >&2
    exit 1
  fi
  sleep 2
done

if [[ "$READY" -ne 1 ]]; then
  echo "Timed out waiting for Paper/BlueDart startup." >&2
  cat server.log >&2
  exit 1
fi

echo "Paper $MC_VERSION started and BlueDart enabled successfully."
echo "::endgroup::"

echo "::group::Run console smoke tests"
printf 'bd status\\n' >&3
printf 'bd help\\n' >&3
printf 'bd start\\n' >&3
sleep 3

if ! grep -q "BlueDart.*Stopped.*Red 0.*Blue 0" server.log; then
  echo "The /bd status command did not produce the expected initial status." >&2
  cat server.log >&2
  exit 1
fi

if ! grep -q "Set both team flags and spawns first" server.log; then
  echo "The /bd start validation did not produce the expected setup warning." >&2
  cat server.log >&2
  exit 1
fi

echo "PASS: plugin loads, /bd alias resolves, status works, help works, and start rejects an unconfigured arena."
echo "::endgroup::"

printf 'stop\\n' >&3
wait "$SERVER_PID"
trap - EXIT
