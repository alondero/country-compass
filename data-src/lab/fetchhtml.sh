#!/bin/bash
# usage: fetchhtml.sh CODE SLUG1 [SLUG2 ...]
code="$1"; shift
mkdir -p /workspace/worldatlas/data-src/lab/$code
i=0
for slug in "$@"; do
  curl -s -A "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Safari/537.36" "https://en.wikipedia.org/wiki/$slug" -o /workspace/worldatlas/data-src/lab/$code/raw_$i.html
  pandoc -f html -t plain --wrap=none /workspace/worldatlas/data-src/lab/$code/raw_$i.html -o /workspace/worldatlas/data-src/lab/$code/wiki_$i.txt 2>/dev/null
  echo "$slug -> $(wc -c < /workspace/worldatlas/data-src/lab/$code/wiki_$i.txt) chars"
  i=$((i+1))
done
