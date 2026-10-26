// The build must fail for the intended reason, not for e.g. an unresolvable artifact.
def log = new File(basedir, 'build.log').text
assert log.contains('neither opencast-svc-impl nor opencast-svc-remote')
