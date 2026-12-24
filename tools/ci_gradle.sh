#!/usr/bin/env bash
# Runs ./gradlew in the current folder for the GitHub workflows, and waits when a download server answers 429 (too many
# requests) instead of failing the build:
#
#     bash "$GITHUB_WORKSPACE/tools/ci_gradle.sh" build --no-daemon --stacktrace
#
# Modrinth allows 300 requests a minute from one address. The pack's mods are over 250, two files each, so a build that
# starts with none of them saved asks for more than a minute's worth and used to fail a few jars short. What did arrive is
# kept in the Gradle home, so the next try only asks for the rest. Maven Central answers 429 now and then too.
# Anything else that goes wrong (a compile error, a failed test) fails at once, with Gradle's own exit code.
# (+e: a failed try is looked at below, not the end of the script)
set +e -u

TRIES=5
# a little over the minute Modrinth counts in (CI_GRADLE_WAIT is for trying this script out)
WAIT="${CI_GRADLE_WAIT:-65}"

log="$(mktemp)"
trap 'rm -f "$log"' EXIT

for ((try = 1; ; try++)); do
	sh ./gradlew "$@" 2>&1 | tee "$log"
	code="${PIPESTATUS[0]}"
	if [ "$code" -eq 0 ]; then
		exit 0
	fi
	if ! grep -q 'Received status code 429 from server' "$log" || [ "$try" -ge "$TRIES" ]; then
		exit "$code"
	fi
	servers="$(grep 'Received status code 429 from server' "$log" | grep -oE 'https?://[^/]+' | sort -u | tr '\n' ' ')"
	echo "::warning::Too many requests for ${servers}(try $try of $TRIES). Waiting ${WAIT} s, then carrying on with what is still missing."
	sleep "$WAIT"
done
