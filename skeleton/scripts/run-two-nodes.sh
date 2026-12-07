#!/usr/bin/env bash
# Starts an admin node and a worker node of the Quarkus Opencast on this machine, with development certificates, so
# that you can poke at them (see skeleton/README.md, "Two nodes on one machine").
#
#   scripts/run-two-nodes.sh [start]   start both (builds the distributions if needed), stay in the foreground,
#                                      Ctrl-C stops both
#   scripts/run-two-nodes.sh stop      stop nodes that were started in the background (with -d)
#   scripts/run-two-nodes.sh status    which processes run, ports, logs
#   scripts/run-two-nodes.sh clean     remove data (database, files, certificates) of the run directory
#
# Options for start:  -d  detach (nodes keep running, stop with "stop");  --build  always rebuild the distributions
# Environment: OC_RUN_DIR (default skeleton/target/two-nodes), ADMIN_PORT (8443), WORKER_PORT (8444),
#   OC_NODE_OPTS (extra JVM options for both nodes, e.g. -Dquarkus.profile=postgresql -Dquarkus.datasource.jdbc.url=...)
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
skeleton="$(dirname "$here")"
run="${OC_RUN_DIR:-$skeleton/target/two-nodes}"
admin_port="${ADMIN_PORT:-8443}"
worker_port="${WORKER_PORT:-8444}"
admin_jar="$skeleton/distributions/admin/target/quarkus-app/quarkus-run.jar"
worker_jar="$skeleton/distributions/worker/target/quarkus-app/quarkus-run.jar"
certs="$run/certs/default"

cmd="start"
detach=false
build=false
for arg in "$@"; do
  case "$arg" in
    start|stop|status|clean) cmd="$arg" ;;
    -d|--detach) detach=true ;;
    --build) build=true ;;
    -h|--help) sed -n '2,13p' "$0"; exit 0 ;;
    *) echo "unknown argument: $arg (see --help)" >&2; exit 2 ;;
  esac
done

pid_alive() { [ -f "$1" ] && kill -0 "$(cat "$1")" 2>/dev/null; }

stop_nodes() {
  for name in admin worker; do
    if pid_alive "$run/$name.pid"; then
      echo "stopping $name (pid $(cat "$run/$name.pid"))"
      kill "$(cat "$run/$name.pid")" 2>/dev/null || true
    fi
  done
  for name in admin worker; do
    for _ in $(seq 1 40); do pid_alive "$run/$name.pid" || break; sleep 0.5; done
    if pid_alive "$run/$name.pid"; then kill -9 "$(cat "$run/$name.pid")" 2>/dev/null || true; fi
    rm -f "$run/$name.pid"
  done
}

start_node() { # name port jar
  local name="$1" port="$2" jar="$3"
  mkdir -p "$run/nodes/$name"
  # shellcheck disable=SC2086  (OC_NODE_OPTS is meant to word-split)
  java ${OC_NODE_OPTS:-} -Dquarkus.http.ssl-port="$port" \
    -Dopencast.node.name="$name" \
    -Dopencast.dev-certs.dir="$run/certs" \
    -Dopencast.storage.dir="$run/storage" \
    -Dopencast.node.dir="$run/nodes/$name" \
    -jar "$jar" > "$run/$name.log" 2>&1 &
  echo $! > "$run/$name.pid"
}

wait_ready() { # name port
  for _ in $(seq 1 120); do
    if curl -s -o /dev/null --cacert "$certs/ca.crt" "https://localhost:$2/services/services.json" 2>/dev/null; then return 0; fi
    pid_alive "$run/$1.pid" || { echo "$1 died, see $run/$1.log" >&2; tail -20 "$run/$1.log" >&2; exit 1; }
    sleep 0.5
  done
  echo "$1 did not become ready, see $run/$1.log" >&2
  exit 1
}

case "$cmd" in
  stop) stop_nodes; exit 0 ;;
  status)
    for name in admin worker; do
      if pid_alive "$run/$name.pid"; then echo "$name: running (pid $(cat "$run/$name.pid")), log $run/$name.log"
      else echo "$name: not running"; fi
    done
    exit 0 ;;
  clean)
    stop_nodes
    rm -rf "$run"
    echo "removed $run"
    exit 0 ;;
esac

if pid_alive "$run/admin.pid" || pid_alive "$run/worker.pid"; then
  echo "nodes of $run are already running; stop them first: $0 stop" >&2
  exit 1
fi
if $build || [ ! -f "$admin_jar" ] || [ ! -f "$worker_jar" ]; then
  echo "building the distributions ..."
  (cd "$skeleton" && ./mvnw -B -q -Padmin,worker -pl distributions/admin,distributions/worker -am package -DskipTests)
fi
mkdir -p "$run"
trap '$detach || stop_nodes' EXIT
trap 'exit 130' INT TERM

# worker first: it creates the database, the certificates and registers its services
start_node worker "$worker_port" "$worker_jar"
wait_ready worker "$worker_port"
start_node admin "$admin_port" "$admin_jar"
wait_ready admin "$admin_port"

cat <<TXT

Admin  node: https://localhost:$admin_port    log: $run/admin.log
Worker node: https://localhost:$worker_port    log: $run/worker.log
Data, database (H2) and certificates: $run

curl needs the CA, and for /internal/** the certificate of a node. Paste this into your shell (bash or zsh):

  C=$certs
  oc()  { curl -s --cacert "\$C/ca.crt" "\$@"; }                                         # external endpoints
  ocn() { curl -s --cacert "\$C/ca.crt" --cert "\$C/admin.crt" --key "\$C/admin.key" "\$@"; }  # /internal/**, as a node

More in skeleton/README.md ("Two nodes on one machine").
TXT

if $detach; then
  echo "Nodes run in the background; stop them with: $0 stop"
  trap - EXIT
  exit 0
fi
echo "Ctrl-C stops both nodes."
while pid_alive "$run/admin.pid" && pid_alive "$run/worker.pid"; do sleep 2; done
echo "a node stopped, see the logs in $run" >&2
