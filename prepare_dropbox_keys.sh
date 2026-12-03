#!/bin/sh
set -eu

if [ "$#" -ne 1 ] || [ -z "$1" ]; then
    echo "Usage: $0 <dropbox-app-key>" >&2
    exit 1
fi

KEY="$1"
case "$KEY" in
    *[!A-Za-z0-9_-]*)
        echo "Error: Dropbox app key may only contain letters, digits, '-' and '_'." >&2
        exit 1
        ;;
esac

PROPS_FILE="local.properties"
if [ -f "$PROPS_FILE" ]; then
    TMP_FILE=$(mktemp "${PROPS_FILE}.XXXXXX")
    awk -v key="$KEY" '
        function has_continuation(line,    n, i) {
            n = 0
            for (i = length(line); i >= 1 && substr(line, i, 1) == "\\"; i--) {
                n++
            }
            return (n % 2) == 1
        }
        BEGIN { updated = 0; in_other_cont = 0; in_dropbox_cont = 0 }
        {
            clean = $0
            sub(/\r$/, "", clean)
            if (in_dropbox_cont) {
                in_dropbox_cont = has_continuation(clean)
                next
            }
            if (in_other_cont) {
                print
                in_other_cont = has_continuation(clean)
                next
            }
            if (clean ~ /^[[:space:]]*($|[#!])/) {
                print
                next
            }
            if (clean ~ /^[[:space:]]*dropboxAppKey([[:space:]]*[:=]|[[:space:]]+|$)/) {
                if (!updated) {
                    print "dropboxAppKey=" key
                    updated = 1
                }
                in_dropbox_cont = has_continuation(clean)
                next
            }
            print
            in_other_cont = has_continuation(clean)
        }
        END {
            if (!updated) {
                if (in_other_cont) {
                    print ""
                }
                print "dropboxAppKey=" key
            }
        }
    ' "$PROPS_FILE" > "$TMP_FILE"
    mv "$TMP_FILE" "$PROPS_FILE"
else
    printf 'dropboxAppKey=%s\n' "$KEY" > "$PROPS_FILE"
fi

echo "Configured dropboxAppKey in gitignored $PROPS_FILE."
echo "Alternatively, pass -PdropboxAppKey=<key> or set DROPBOX_APP_KEY=<key> when building."
