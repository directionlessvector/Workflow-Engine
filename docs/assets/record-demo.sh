#!/usr/bin/env bash
# Re-records docs/assets/demo.gif from a REAL run of demo/crash-recovery.sh.
#   needs: asciinema, agg (brew install asciinema agg), Docker, JDK 21, curl, jq.
# raw.cast is the untouched recording; demo.cast is raw.cast with whole events dropped and re-paced (trim-cast.py);
# demo.gif is demo.cast rendered by agg. Nothing is typed or edited by hand.
set -euo pipefail
cd "$(dirname "$0")/../.."
asciinema rec -f asciicast-v2 --overwrite --quiet -c ./demo/crash-recovery.sh docs/assets/raw.cast
python3 docs/assets/trim-cast.py docs/assets/raw.cast docs/assets/demo.cast 92 40
agg --font-size 20 --theme dracula --last-frame-duration 4 docs/assets/demo.cast docs/assets/demo.gif
ls -l docs/assets/demo.gif
