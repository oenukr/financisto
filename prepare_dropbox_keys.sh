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
        function process_line(line, suffix) {
            if (in_dropbox_cont) {
                in_dropbox_cont = has_continuation(line)
                return
            }
            if (in_other_cont) {
                print line suffix
                in_other_cont = has_continuation(line)
                return
            }
            if (line ~ /^[[:space:]]*($|[#!])/) {
                print line suffix
                return
            }
            if (line ~ /^[[:space:]]*dropboxAppKey([[:space:]]*[:=]|[[:space:]]+|$)/) {
                if (!updated) {
                    print "dropboxAppKey=" key suffix
                    updated = 1
                }
                in_dropbox_cont = has_continuation(line)
                return
            }
            print line suffix
            in_other_cont = has_continuation(line)
        }
        BEGIN { updated = 0; in_other_cont = 0; in_dropbox_cont = 0 }
        {
            rec = $0
            had_crlf = sub(/\r$/, "", rec)
            if (rec == "") {
                process_line("", had_crlf ? "\r" : "")
                next
            }
            n = split(rec, parts, "\r")
            suffix = (n == 1 && had_crlf) ? "\r" : ""
            for (k = 1; k <= n; k++) {
                process_line(parts[k], suffix)
            }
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
