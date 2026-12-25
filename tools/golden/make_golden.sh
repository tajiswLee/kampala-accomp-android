#!/bin/zsh
# 맥 저장소의 핵심 로직으로 기준 음 목록(golden)을 다시 뽑는다. 맥 코드는 읽기만 한다.
# 사용: tools/golden/make_golden.sh [맥 저장소 경로]
set -e
HERE=${0:A:h}
ROOT=${HERE:h:h}
MAC=${1:-$ROOT/../261128_맥용악보반주}
CORE=$MAC/Sources/AccompCore
BIN=$(mktemp -d)/golden
swiftc -O -swift-version 6 -o "$BIN" "$CORE/Song.swift" "$CORE/Chord.swift" "$CORE/Fermata.swift" "$CORE/Conductor.swift" "$CORE/Arranger.swift" "$HERE/main.swift"
OUT=$ROOT/core/src/test/resources/golden
mkdir -p "$OUT"
for f in "$ROOT"/core/src/test/resources/songs/*.json; do
  "$BIN" "$HERE/scenarios.json" "$f" "$OUT/${f:t}"
done
echo "맥 저장소 커밋: $(git -C "$MAC" rev-parse --short HEAD)$(git -C "$MAC" diff --quiet HEAD -- Sources/AccompCore || echo " + 커밋 전 변경($(date +%m/%d))")" > "$OUT/SOURCE.txt"
