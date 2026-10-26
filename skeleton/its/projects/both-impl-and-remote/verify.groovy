// The build must fail for the intended reason, not for e.g. an unresolvable artifact.
def log = new File(basedir, 'build.log').text
assert log.contains('contains both opencast-svc-impl and opencast-svc-remote')
