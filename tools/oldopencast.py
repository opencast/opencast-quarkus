"""Where the old Opencast is: old-opencast/ in the main checkout of this repository, at the commit the project pins.

`tools/fetch-opencast.sh` creates it. A worktree of the repository uses the checkout of the main one. Nothing is
configurable on purpose: the version is a source of errors, so it is checked on every use.

    import oldopencast
    root = oldopencast.path()      # exits with a message that says what to do when it is missing or at another commit
"""
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def pin():
    with open(os.path.join(ROOT, 'reference', 'versions.env')) as f:
        m = re.search(r'^OC_COMMIT=([0-9a-f]+)', f.read(), re.M)
    if not m:
        sys.exit('OC_COMMIT is missing in reference/versions.env')
    return m.group(1)


def _main_checkout():
    """The main checkout of the repository (ROOT itself unless ROOT is a worktree)."""
    try:
        common = subprocess.run(['git', '-C', ROOT, 'rev-parse', '--path-format=absolute', '--git-common-dir'],
                                capture_output=True, text=True, check=True).stdout.strip()
        if os.path.basename(common) == '.git':
            return os.path.dirname(common)
    except (OSError, subprocess.CalledProcessError):
        pass
    return ROOT


def path():
    d = os.path.join(_main_checkout(), 'old-opencast')
    if not os.path.isdir(d):
        sys.exit('The old Opencast checkout is missing (expected at %s). Run tools/fetch-opencast.sh' % d)
    try:
        head = subprocess.run(['git', '-C', d, 'rev-parse', 'HEAD'], capture_output=True, text=True,
                              check=True).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        head = 'unknown'
    if head != pin():
        sys.exit('The old Opencast checkout %s is at %s, the project pins %s. Run tools/fetch-opencast.sh'
                 % (d, head, pin()))
    return d
