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
        BEGIN { updated = 0 }
        /^[[:space:]]*dropboxAppKey([[:space:]]*[:=]|[[:space:]]+|$)/ {
            if (!updated) {
                print "dropboxAppKey=" key
                updated = 1
            }
            next
        }
        { print }
        END {
            if (!updated) {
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
