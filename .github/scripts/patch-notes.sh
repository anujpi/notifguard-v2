#!/usr/bin/env bash
# The patch notes of one version: its part of CHANGELOG.md, the issues closed and the pull requests merged since the
# release before, and how to check the file.
set -euo pipefail
tag=$1
version=${tag#v}
repo=$GITHUB_REPOSITORY

awk -v version="$version" '/^## /{on = ($2 == version); next} on' CHANGELOG.md | sed '/./,$!d'

before=$(gh api "repos/$repo/releases?per_page=100" --jq '[.[] | select(.draft or .prerelease | not)][0] | select(.) | [.tag_name, .published_at] | @tsv')
# The first release has nothing to be compared with.
if [ -n "$before" ]; then
  IFS=$'\t' read -r last since <<< "$before"
  issues=$(gh api --paginate "repos/$repo/issues?state=closed&since=$since&per_page=100" | jq -rs --arg since "$since" '
    # Anyone can write a title. It is shown as plain words: no links, pictures, or names that would be told.
    def plain: gsub("[\\r\\n]+"; " ") | gsub("(?<c>[\\\\`*_\\[\\]<>!#|~])"; "\\\(.c)") | gsub("@"; "@\u200b") | gsub("://"; ":\u200b//");
    def group: [.labels[].name] | if any(. == "security") then 0
      elif any(. == "enhancement" or . == "feature") then 1 elif any(. == "bug") then 2 else 3 end;
    add // [] | map(select(.pull_request == null and .state_reason == "completed" and .closed_at > $since)
      | select(any(.labels[]; .name == "skip-notes") | not))
    | group_by(group)[] | "### \(["Security", "Features", "Fixes", "Other"][.[0] | group])", "",
      (sort_by(.number)[] | "- \(.title | plain) ([#\(.number)](\(.html_url)))"), ""')
  if [ -n "$issues" ]; then printf '\n## Issues closed\n\n%s\n' "$issues"; fi
  printf '\n'
  gh api "repos/$repo/releases/generate-notes" -f tag_name="$tag" -f previous_tag_name="$last" --jq .body
fi

cat <<END

## The file

- SHA-256 of \`NotifGuard-$version.apk\`: \`$(sha256sum "NotifGuard-$version.apk" | cut -d' ' -f1)\`
- SHA-256 of the certificate it is signed with: \`$(cat signer.txt)\`. It is the same for every release.
END
