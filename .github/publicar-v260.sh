#!/usr/bin/env bash
set -euo pipefail

repo=zjuqni/Aprovecha
tag=v2.6.0
plan_asset=plan-publicacion-v2.6.0.tar.gz
apk=Aprovecha-2.6.0-ALPHA.apk
final_tree=f0d8181a38e64682ecd381abaac92070e65d615d
plan_sha=db71b49f3ca8f29556460587f4d543dd8a2b42fb0a199d5ec667514f29f0e098
deadline=1796990400
interval=1500
script_dir=$(cd "$(dirname "$0")" && pwd)
cd "$script_dir/.."
scratch=$(mktemp -d)
export GIT_TERMINAL_PROMPT=0
git config --local user.name 'Juan Martinez'
git config --local user.email '224661892+zjuqni@users.noreply.github.com'
git config --local commit.gpgsign false

source_tree() (
  export GIT_INDEX_FILE="$scratch/verification-index"
  git read-tree "$1"
  git update-index --force-remove -- .github/workflows/publicacion-v260.yml .github/publicar-v260.sh
  git write-tree
)

fail() {
  printf 'Error: %s\n' "$1" >&2
  exit 1
}

load_plan() {
  if [[ ! -f "$scratch/trees.txt" ]]; then
    gh release download "$tag" --repo "$repo" --pattern "$plan_asset" --dir "$scratch"
    printf '%s  %s\n' "$plan_sha" "$scratch/$plan_asset" | sha256sum --check --status
    tar -xzf "$scratch/$plan_asset" -C "$scratch"
  fi
  mapfile -t trees < "$scratch/trees.txt"
  patches=("$scratch/"*.patch)
  [[ ${#trees[@]} == 17 && ${#patches[@]} == 16 && ${trees[16]} == "$final_tree" ]]
}

refresh_main() {
  git fetch --quiet origin refs/heads/main:refs/remotes/origin/main
  git switch --quiet --detach refs/remotes/origin/main
  count=$(git rev-list --count HEAD)
  case "$count" in
    1[0-6]|[1-9])
      load_plan
      [[ "$(source_tree HEAD)" == "${trees[count-1]}" ]] || fail 'main cambió fuera de la publicación programada.'
      ;;
    17)
      [[ "$(source_tree HEAD)" == "$final_tree" ]] || fail 'El árbol final no coincide con la app validada.'
      ;;
    18)
      [[ "$(source_tree HEAD^)" == "$final_tree" ]] || fail 'La base de la release no coincide.'
      [[ "$(git diff --name-only HEAD^ HEAD)" == README.md ]] || fail 'main contiene cambios inesperados.'
      ;;
    *) fail 'Cantidad de commits inesperada en main.' ;;
  esac
}

download_line="**[Descargar Aprovecha 2.6.0 para Android](https://github.com/$repo/releases/download/$tag/$apk)**"
verify_release() {
  local source_commit=$1
  gh release view "$tag" --repo "$repo" --json isDraft,assets --jq \
    '(if .isDraft then error("La release sigue en borrador") else . end) | [(.assets[].name)] | sort | join(",")' |
    grep -Fx "$apk,SHA256SUMS"
  [[ "$(git ls-remote --refs origin "refs/tags/$tag" | cut -f1)" == "$source_commit" ]] ||
    fail 'La etiqueta del APK apunta a otro commit.'
}

publish_release() {
  local commit assets is_draft
  commit=$(git rev-parse HEAD)
  is_draft=$(gh release view "$tag" --repo "$repo" --json isDraft --jq .isDraft)
  if [[ "$is_draft" == true ]]; then
    assets=$(gh release view "$tag" --repo "$repo" --json assets --jq '[.assets[].name] | sort | join(",")')
    case "$assets" in
      "$apk,SHA256SUMS,$plan_asset")
        gh release delete-asset "$tag" "$plan_asset" --repo "$repo" --yes
        ;;
      "$apk,SHA256SUMS") ;;
      *) fail 'La release contiene archivos inesperados.' ;;
    esac
    gh release edit "$tag" --repo "$repo" --target "$commit" --draft=false
  fi
  verify_release "$commit"
  python3 - "$download_line" <<'PY'
import sys
from pathlib import Path
path = Path("README.md")
content = path.read_text()
marker = "## Qué puedes hacer"
assert content.count(marker) == 1
path.write_text(content.replace(marker, sys.argv[1] + "\n\n" + marker, 1))
PY
  git add -- README.md
  git diff --cached --check
  git commit --quiet -m 'Añade la descarga del APK 2.6.0 al README'
  git push origin HEAD:refs/heads/main
}

if [[ "${1:-}" == --check ]]; then
  refresh_main
  gh release view "$tag" --repo "$repo" --json assets --jq '.assets[].name' | grep -Fx "$apk"
  printf 'Publicación verificada. Commits en main: %s.\n' "$count"
  exit 0
fi

worker_end=$(($(date +%s) + 13500))
while :; do
  refresh_main
  if [[ "$count" == 18 ]]; then
    grep -Fx "$download_line" README.md >/dev/null
    verify_release "$(git rev-parse HEAD^)"
    gh workflow disable publicacion-v260.yml --repo "$repo"
    printf 'Publicación completa. El workflow se desactivó.\n'
    exit 0
  fi

  now=$(date +%s)
  [[ "$now" -lt "$deadline" ]] || fail 'Se alcanzó el plazo de las 07:00 de Ecuador.'
  last_time=$(git show -s --format=%ct HEAD)
  remaining=$((18 - count))
  gap=$(((deadline - 600 - last_time) / remaining))
  if (( gap > interval )); then gap=$interval; fi
  if (( gap < 600 )); then gap=600; fi
  due=$((last_time + gap))

  if (( now < due )); then
    if (( due > worker_end )); then
      gh workflow run publicacion-v260.yml --repo "$repo" --ref main
      printf 'Se programó el siguiente tramo en GitHub Actions.\n'
      exit 0
    fi
    wait_for=$((due - now))
    if (( wait_for > 300 )); then wait_for=300; fi
    printf 'Siguiente subida desde %s UTC.\n' "$(date -u -d "@$due" '+%H:%M')"
    sleep "$wait_for"
    continue
  fi

  if [[ "$count" == 17 ]]; then
    publish_release
    continue
  fi

  git am --ignore-date --no-gpg-sign "${patches[count-1]}"
  [[ "$(source_tree HEAD)" == "${trees[count]}" ]] || fail 'El commit no coincide con la copia revisada.'
  [[ "$(git show -s --format=%ae HEAD)" == '224661892+zjuqni@users.noreply.github.com' ]] ||
    fail 'La autoría del commit no coincide.'
  git diff --check HEAD^ HEAD
  git push origin HEAD:refs/heads/main
  printf 'Publicado %s de 17.\n' "$((count + 1))"
done
