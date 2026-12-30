#!/usr/bin/env bash
set -euo pipefail

baseline=HEAD
legacy_oracle=d9d4edd7586e4134e5e3b7f6c805f73956f90e63
here=$(cd -- "$(dirname -- "$0")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
case "${1:-console}" in
    console) main=NativeCheckConsole ;;
    qualify|qualify-historical) main=Qualification ;;
    projection) main=ProjectionControl ;;
    projection-boundary) main=ProjectionBoundaryProbe ;;
    residue) main=ResidueQualification ;;
    witness-runtime) main=WitnessRuntimeQualification ;;
    native-separation) main=NativeSeparationQualification ;;
    native-cut) main=NativeCutQualification ;;
    native-residue) main=NativeResidueQualification ;;
    native-runtime) main=NativeRuntimeQualification ;;
    automate|automate-historical|budget)
        main=NativeCheckConsole
        dest=$(realpath -m "${2:?Usage: bash run.sh automate|automate-historical|budget OUTPUT_DIRECTORY}")
        ;;
    *) echo 'Usage: bash run.sh [console|qualify|qualify-historical|residue|projection|projection-boundary|budget OUTPUT_DIRECTORY|automate OUTPUT_DIRECTORY|automate-historical OUTPUT_DIRECTORY]' >&2; exit 2 ;;
esac
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/base" "$work/classes" "$work/home"
git -C "$repo" archive "$baseline" kanger/src | tar -x -C "$work/base"
find "$work/base/kanger/src" -name '*.java' -print > "$work/sources"
# Keep the original assertion code reproducible from its exact committed revision.
drivers=("$here/"*.java)
if [[ "${1:-}" == qualify-historical ]]; then
    git -C "$repo" show "$legacy_oracle:experiments/dmz-native-check/Qualification.java" > "$work/Qualification.java"
    for i in "${!drivers[@]}"; do
        if [[ "${drivers[i]}" == "$here/Qualification.java" ]]; then
            drivers[i]="$work/Qualification.java"
        fi
    done
fi
javac -encoding UTF-8 -d "$work/classes" @"$work/sources" "${drivers[@]}"
cd "$work"
if [[ "${1:-}" == budget ]]; then
    python3 "$here/qualify-budget.py" "$dest" java -Duser.home="$work/home" -cp "$work/classes" "org.kanger.$main"
elif [[ "${1:-}" == automate || "${1:-}" == automate-historical ]]; then
    oracle="$here/qualify-opinions.py"
    if [[ "${1:-}" == automate-historical ]]; then
        oracle="$work/qualify-opinions.py"
        git -C "$repo" show "$legacy_oracle:experiments/dmz-native-check/qualify-opinions.py" > "$oracle"
    fi
    python3 "$oracle" "$dest" java -Duser.home="$work/home" -cp "$work/classes" "org.kanger.$main"
else
    java -Duser.home="$work/home" -cp "$work/classes" "org.kanger.$main"
fi
