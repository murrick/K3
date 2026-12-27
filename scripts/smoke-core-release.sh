#!/usr/bin/env bash
set -euo pipefail

archive="$(realpath "${1:?pass the Core release archive}")"
scratch="$(mktemp -d)"
trap 'rm -rf "$scratch"' EXIT
mkdir "$scratch/install" "$scratch/home"
cd "$scratch/install"
unzip -q "$archive"
sha256sum -c SHA256SUMS
export HOME="$scratch/home"
unset KANGER_OPTIONS
jar=kanger-core-3.7.1.jar
java -Duser.home="$HOME" -jar "$jar" --help | grep -F 'KANGER III, Version 3.7.1'

cat <<'SCENE' | timeout 30 java -Duser.home="$HOME" -jar "$jar" -S > first.log 2>&1
!@x a(x)->b(9);
!a(1);
?b(9);
?
?b(9);
use smoke
!@a $u rel(a,u);
!@x rel(1,x)->hit(x);
?$x hit(x);
close
quit
y
SCENE
test "$(grep -Fc 'Result: TRUE' first.log)" -eq 3
grep -Fq 'No Collisions in Program' first.log
grep -Fq 'Database smoke closed' first.log

cat <<'SCENE' | timeout 30 java -Duser.home="$HOME" -jar "$jar" -S > reopen.log 2>&1
use smoke
?$x hit(x);
close
quit
y
SCENE
test "$(grep -Fc 'Result: TRUE' reopen.log)" -eq 1
grep -Fq 'Database smoke closed' reopen.log
if grep -Ei 'Exception|Runtime error|Storage error' first.log reopen.log; then
    exit 1
fi
echo 'CORE_RELEASE_SMOKE_PASS memory CHECK and DUMB reopen in a separate process'
