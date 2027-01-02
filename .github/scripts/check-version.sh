#!/usr/bin/env bash
# The tag has to say what the app says, and the app has to be newer than every release before it,
# or the updater on people's phones turns the file down. Needs the whole history.
set -euo pipefail
tag=$1
gradle=app/build.gradle.kts
value() { grep -oP "$1 = \"?\K[0-9.]+" || true; }
stop() { echo "::error::$1"; exit 1; }

name=$(value versionName < $gradle)
code=$(value versionCode < $gradle)
[ "v$name" = "$tag" ] || stop "The tag is $tag, but versionName in $gradle is $name."
git merge-base --is-ancestor HEAD origin/main || stop "$tag is not on main. Merge first, then tag."
grep -q "^## $name\b" CHANGELOG.md || stop "CHANGELOG.md has no \"## $name\"."

while read -r old; do
  [ "$old" = "$tag" ] && continue
  before=$(git show "$old:$gradle" | value versionCode)
  [ -z "$before" ] || [ "$code" -gt "$before" ] || stop "versionCode is $code, and $old already had $before. Raise it."
  [ "$(printf '%s\n' "$old" "$tag" | sort -V | tail -1)" = "$tag" ] || stop "$old is newer than $tag."
done < <(git tag --list 'v[0-9]*')
echo "$tag, versionCode $code"
