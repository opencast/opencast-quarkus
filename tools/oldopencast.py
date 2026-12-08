"""Where the old Opencast is: old-opencast/ of the main checkout, at the commit the project pins.

All the knowledge (location, pin, check) is in tools/fetch-opencast.sh; this is only the way for the Python tools to ask.
It never downloads: when the checkout is missing or at another commit it exits with the message of the script.

    import oldopencast
    root = oldopencast.path()
"""
import os
import subprocess
import sys


def path():
    script = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'fetch-opencast.sh')
    result = subprocess.run([script, '--path'], capture_output=True, text=True)
    if result.returncode != 0:
        sys.exit(result.stderr.strip() or 'tools/fetch-opencast.sh --path failed')
    return result.stdout.strip()
