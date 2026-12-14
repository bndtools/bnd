#!/usr/bin/env bash
set -ev
./gradlew --no-daemon --version
for attempt in 1 2 3 4 5; do
    if ./mvnw --version; then
        break
    fi
    if [[ $attempt -eq 5 ]]; then
        exit 1
    fi
    sleep $((attempt * 5))
done
./gradlew --no-daemon -Dmaven.repo.local=dist/m2 --continue testClasses :dist:jarDependencies "$@"
./gradlew --no-daemon -Dmaven.repo.local=dist/m2 --continue :gradle-plugins:testClasses
./mvnw -Dmaven.repo.local=dist/m2 --batch-mode --no-transfer-progress test-compile
