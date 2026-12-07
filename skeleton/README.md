# Opencast Quarkus

*-work in progress-*  
In this repo we will rewrite Opencast as [Quarkus](https://quarkus.io/) project and will also document the ongoing 
process and discuss required changes.

### The problem
- we currently can’t update to Spring Security 6 and need another solution (https://github.com/opencast/opencast/issues/6991)
  -  this is a problem bc there are open security issues that won’t be patched
  - Harvard made it possible to get to Spring Security 5
    - fixes most critical vulnerabilities, but that’s also out of support already
    - https://github.com/opencast/opencast/pull/7371
    - blocked bc CFX 4 implementation of Jakarta EE not available for OSGI
- We only use spring security in the kernel, and only a small part of it
- Updating jetty -> get rid if ops4j

### Why Quarkus  
- replace both Spring Security & Osgi: framework will change, but we can keep the modular structure 
- from RedHat
- implements jax-rs
- direct Jakarta EE impl. -> switch to other Jakarta EE impl. is easier

Advantages:
- good dev mode with hot reload
- starts dependencies as containers automatically
- quick startup times
- good documentation
- Kubernetes-native / create container images with the framework
- no application server needed

Disadvantages:
- doesn’t support as many auth methods as spring (see below)


There has already been a Quarkus Workshop: [Opencast Explore Quarkus Workshop](https://explore.opencast.org/webinars/v/D2c05bkb7EJ)

## Building
The project uses the Maven wrapper; see [distributions/README.md](distributions/README.md) for the distributions,
[modules/README.md](modules/README.md) for the subproject layout and the enforced build rules and
[its/README.md](its/README.md) for the tests of those rules (`./mvnw -Pits verify`).
`code-samples/project-structure` is the prototype this skeleton grew out of.

## Two nodes on one machine (Phase 1 milestone)
An **admin** node and a **worker** node as two JVM processes: different node certificates, one port each, a shared H2
database and storage directory. The admin node calls the worker through the remote proxy
(`inspection-service-remote`, mTLS), the dispatcher of the admin node dispatches the job to the worker
(`POST /internal/inspection/dispatch`), the worker runs `ffprobe` and the registry holds the result. Needs Java 21 and
`ffmpeg`/`ffprobe` on the PATH.

```bash
scripts/run-two-nodes.sh            # builds if needed, starts worker (8444) and admin (8443), Ctrl-C stops both
scripts/run-two-nodes.sh -d         # same, in the background; later: scripts/run-two-nodes.sh stop | status | clean
```
Logs, database, files and certificates are in `skeleton/target/two-nodes` (`OC_RUN_DIR`, `ADMIN_PORT`, `WORKER_PORT`
change that). The script prints the shell helpers below; with them (bash or zsh):

```bash
C=skeleton/target/two-nodes/certs/default      # the script prints the absolute path
oc()  { curl -s --cacert "$C/ca.crt" "$@"; }                                           # external endpoints
ocn() { curl -s --cacert "$C/ca.crt" --cert "$C/admin.crt" --key "$C/admin.key" "$@"; }  # /internal/**, as a node
A=https://localhost:8443; W=https://localhost:8444

oc  $A/services/services.json                  # registered services of the cluster: inspection on the worker (8444)
ocn $A/internal/services/hosts.json            # host registrations: admin and worker, both online
ocn $A/internal/services/statistics.json       # per service: running / queued jobs, mean run time

ffmpeg -v error -f lavfi -i testsrc=duration=3:size=640x360:rate=25 -f lavfi -i sine=duration=3 -shortest \
  -c:v libx264 -pix_fmt yuv420p -c:a aac /tmp/demo.mp4
URI=$(ocn -F "file=@/tmp/demo.mp4;filename=demo.mp4" $A/internal/files/mediapackage/demo-mp/demo-track)   # upload to the admin node's file repository
echo $URI                                      # https://localhost:8443/files/mediapackage/demo-mp/demo-track/demo.mp4
oc  "$A/dev/inspect?uri=$URI"                  # submit the inspection job on the admin node -> job XML, status QUEUED
oc  $A/dev/job/1                               # a few seconds later: FINISHED, processingHost = the worker, payload = the track
ocn $A/internal/services/job/1.xml             # the same job through the registry's own endpoint

# the same checks as a script (hosts, registry endpoints, upload, inspect and enrich jobs, incident texts):
scripts/check-two-nodes.sh
# PostgreSQL or MariaDB instead of H2: build with -Dquarkus.profile=postgresql (or mariadb), start a database container,
# then OC_NODE_OPTS="-Dquarkus.profile=postgresql -Dquarkus.datasource.jdbc.url=jdbc:postgresql://localhost:5432/opencast \
#   -Dquarkus.datasource.username=... -Dquarkus.datasource.password=..." scripts/run-two-nodes.sh -d

curl -sI --cacert "$C/ca.crt" $W/internal/inspection/dispatch | head -1    # 401: no client certificate
ocn -I $W/internal/inspection/dispatch | head -1                          # 200: with a node certificate
```
`/dev/*` (module `dev-tools`) exists only to have something to call on the admin node; production builds leave it out
(`-Dno-dev`). Look into the logs to follow the job: `admin.log` ("Dispatching job 1 to https://localhost:8444 ..."),
`worker.log` (ffprobe run). Stopping a node: the H2 mode used here closes the database before the node can unregister
itself, so the other node marks its services offline through the heartbeat (a few seconds) instead.

The automated version of the same scenario is `distributions/ittests` (two processes, free ports, temporary
directories, development CA, asserts dispatch to the worker, 401 without certificate, heartbeat):

```bash
./mvnw -B -Ptwo-node -pl distributions/ittests -am verify -Dtest=NoSuch -Dsurefire.failIfNoSpecifiedTests=false
```
(`-Dtest=NoSuch ...` only skips the unit tests of the upstream subprojects; the test is skipped with a message if
`ffmpeg`/`ffprobe` are missing.)
