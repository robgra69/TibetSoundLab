#!/usr/bin/env bash
# Banco di prova del motore audio con campane sintetiche dai valori noti (verità di riferimento).
# Requisiti: Java 17+ e il compilatore Kotlin (kotlinc 2.0.x, https://github.com/JetBrains/kotlin/releases).
# Uso:  KOTLINC_HOME=/percorso/kotlinc ./validation/run.sh
set -e
KC="${KOTLINC_HOME:?imposta KOTLINC_HOME (cartella di kotlinc)}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SRC="$ROOT/app/src/main/java/com/tibetsound/lab"
OUT="$(mktemp -d)"
CP="$KC/lib/kotlinx-coroutines-core-jvm.jar"
STUBS=$(find "$ROOT/validation/stubs" -name '*.kt')
for T in Test1_accuratezza Test3_robustezza; do
  "$KC/bin/kotlinc" -nowarn -cp "$CP" $STUBS \
    "$SRC/dsp/AudioAnalyzerEngine.kt" "$SRC/dsp/FftMath.kt" "$SRC/domain/scoring/QualityScorer.kt" \
    "$ROOT/validation/Bowl.kt" "$ROOT/validation/$T.kt" -d "$OUT/$T"
  CLASS="${T}Kt"
  echo "################ $T ################"
  java -cp "$OUT/$T:$KC/lib/kotlin-stdlib.jar:$CP" "$CLASS"
done
