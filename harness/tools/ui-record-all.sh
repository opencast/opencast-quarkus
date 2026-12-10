#!/bin/sh
# Re-record the Admin UI / player flows of the corpus into corpus-src/ui-recordings/ (needs node with the one-time Playwright setup of tools/ui-record.mjs, and a running reference with some data).
# Usage: tools/ui-record-all.sh [EVENT_ID]   (EVENT_ID: a published event for the player pages)
cd "$(dirname "$0")/.." || exit 1
R=/admin-ui/index.html; D=corpus-src/ui-recordings; B="http://localhost:8080 admin:opencast"; E="${1:-none}"
u() { out="$1"; shift; node tools/ui-record.mjs "$D/$out" $B "$@" || echo "FAILED $out"; }
u admin-events.json "$R#/events/events" --click 'css:tbody tr:first-child .action-cell-button' --click Metadata --click Assets --click Publications --click Workflows --click 'Access policy' --click Comments --click Statistics
u admin-event-wizard.json "$R#/events/events" --click 'Add event' --click 'Next step' --click 'Next step' --click 'Next step' --click 'Next step'
u admin-series.json "$R#/events/series" --click 'css:tbody tr:first-child .action-cell-button' --click 'Access policy' --click Theme --click Statistics
u admin-series-wizard.json "$R#/events/series" --click 'Add series' --click 'Next step' --click 'Next step'
u admin-users.json "$R#/users/users" --click 'css:tbody tr:first-child .action-cell-button'
u admin-groups.json "$R#/users/groups" --click 'css:tbody tr:first-child .action-cell-button'
u admin-acls.json "$R#/users/acls" --click 'css:tbody tr:first-child .action-cell-button'
u admin-themes.json "$R#/configuration/themes" --click 'css:tbody tr:first-child .action-cell-button'
u admin-playlists.json "$R#/events/playlists" --click 'Add playlist'
u admin-system.json "$R#/systems/jobs" "$R#/systems/servers" "$R#/systems/services" "$R#/recordings/recordings" "$R#/statistics/organization" "$R#/about/imprint" "$R#/about/privacy"
u player.json "/play/$E" "/paella8/ui/watch.html?id=$E" "/engage/ui/watch.html?id=$E" "/editor-ui/index.html?id=$E" "/studio/index.html" "/ltitools/index.html"
