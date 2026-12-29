#!/usr/bin/env bash
set -euo pipefail
here=$(cd -- "$(dirname -- "$0")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/core" "$work/classes" "$work/home"
git -C "$repo" archive HEAD kanger/src | tar -x -C "$work/core"
find "$work/core/kanger/src" -name '*.java' -print > "$work/sources"
javac -encoding UTF-8 -d "$work/classes" @"$work/sources" "$here/PassObservationQualification.java" "$here/ObservationNamespaceProbe.java" "$here/../dmz-native-check/"{NativeOpinionPass,PassObservation,NativeSeparation}.java
cd "$work"
java -Duser.home="$work/home" -cp "$work/classes" org.kanger.PassObservationQualification
java -Duser.home="$work/home" -cp "$work/classes" org.kanger.ObservationNamespaceProbe
