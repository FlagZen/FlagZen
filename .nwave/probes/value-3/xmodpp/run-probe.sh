#!/bin/sh
# Reproduces the value-3 probe. Run from the repository root.
set -e
P=.nwave/probes/value-3/xmodpp
CORE=flagzen-core/build/libs/flagzen-core-1.2.0-SNAPSHOT.jar
JP=$(find "$HOME/.gradle/caches/modules-2" -name 'javapoet-1.13.0.jar' | head -1)
rm -rf "$P/out" "$P/gen" "$P/jars" "$P/apijar"
mkdir -p "$P/out/api" "$P/out/impl" "$P/out/merged" "$P/out/run" "$P/gen/api" "$P/gen/impl" "$P/jars"
javac -cp "$CORE" -processorpath "$CORE:$JP" -d "$P/out/api" -s "$P/gen/api" "$P"/api/com/example/api3/*.java > "$P/api-compile.log" 2>&1
javac -cp "$CORE:$P/out/api" -processorpath "$CORE:$JP" -d "$P/out/impl" -s "$P/gen/impl" "$P"/impl/com/example/impl3/*.java > "$P/impl-compile.log" 2>&1
javac -cp "$CORE:$P/out/api:$P/out/impl" -d "$P/out/merged" "$P"/merged/com/example/api3/*.java > "$P/merged-compile.log" 2>&1
javac -cp "$CORE:$P/out/api" -d "$P/out/run" "$P"/run/com/example/run3/*.java > "$P/run-compile.log" 2>&1
cp -R "$P/out/api" "$P/apijar"; rm -rf "$P/apijar/META-INF"
mkdir -p "$P/out/merged/META-INF/services"
echo com.example.api3.MergedPpCheckoutMetadata > "$P/out/merged/META-INF/services/com.flagzen.spi.FeatureMetadata"
jar -cf "$P/jars/api.jar" -C "$P/apijar" .
jar -cf "$P/jars/api-own-metadata.jar" -C "$P/out/api" .
jar -cf "$P/jars/impl.jar" -C "$P/out/impl" .
jar -cf "$P/jars/merged.jar" -C "$P/out/merged" .
jar -cf "$P/jars/run.jar" -C "$P/out/run" .
java -cp "$CORE:$P/jars/api.jar:$P/jars/impl.jar:$P/jars/merged.jar:$P/jars/run.jar" com.example.run3.PpRunner > "$P/dispatch-run.log" 2>&1
echo "merged run exit=$?"
set +e
java -cp "$CORE:$P/jars/api-own-metadata.jar:$P/jars/impl.jar:$P/jars/run.jar" com.example.run3.PpRunner > "$P/no-contribution-run.log" 2>&1
echo "no-contribution run exit=$?"
