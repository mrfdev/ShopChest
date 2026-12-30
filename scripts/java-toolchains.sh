#!/bin/sh
# Sourced by gradlew before starting any JVM. Keep this POSIX sh compatible.
shopchest_java_error() {
    printf 'ShopChest Java setup: %s\n' "$*" >&2
    exit 1
}

# These JVM-wide options can alter the properties used to validate an installation.
for shopchest_options in "${JAVA_TOOL_OPTIONS:-}" "${JDK_JAVA_OPTIONS:-}" "${_JAVA_OPTIONS:-}"; do
    [ -z "$shopchest_options" ] || shopchest_java_error \
        'Unset JAVA_TOOL_OPTIONS, JDK_JAVA_OPTIONS and _JAVA_OPTIONS; use JAVA_OPTS for Gradle JVM tuning.'
done

# Reject legacy/competing selectors, including split --project-prop/--system-prop forms.
for shopchest_arg in "$@" "${JAVA_OPTS:-}" "${GRADLE_OPTS:-}"; do
    case "$shopchest_arg" in
        --dependency-verification=strict|-Fstrict) ;;
        --dependency-verification*|-F*)
            shopchest_java_error 'ShopChest requires strict Gradle dependency verification.' ;;
        *shopchestBuild=*|*shopchestVersion=*|*shopchestJavaVersion=*|*shopchestRuntimeJavaVersion=*|*shopchestPaper*=*)
            shopchest_java_error 'Do not override release metadata. Edit the owning gradle.properties before building.' ;;
        *org.gradle.java.*|*org.gradle.jvmargs*|*shopchestTestJavaVersion*|*java.home*|*java.vendor*|*java.version*|*java.specification.version*)
            shopchest_java_error 'Do not override Java selection with Gradle/JVM properties. Use ONE_MB_BUILD_JAVA_HOME and ONE_MB_TEST_JAVA_HOME for installed Oracle JDKs.' ;;
    esac
done

# Daemon criteria take precedence over org.gradle.java.home, even with --no-daemon.
for shopchest_criteria in "$APP_HOME/gradle/gradle-daemon-jvm.properties" "$APP_HOME/build-logic/gradle/gradle-daemon-jvm.properties"; do
    [ ! -f "$shopchest_criteria" ] || shopchest_java_error \
        "Remove stale daemon JVM criteria from $shopchest_criteria; the wrapper selects the validated Oracle JDK 25."
done

shopchest_select_jdk() {
    shopchest_major=$1
    shopchest_home=$2
    shopchest_override=$3
    if [ -z "$shopchest_home" ]; then
        [ -x /usr/libexec/java_home ] || shopchest_java_error \
            "Set $shopchest_override to an installed Oracle JDK $shopchest_major (automatic discovery requires macOS)."
        shopchest_home=$(/usr/libexec/java_home -F -v "$shopchest_major" 2>/dev/null) || shopchest_java_error \
            "Oracle JDK $shopchest_major is unavailable. Install it or set $shopchest_override. No JDK will be downloaded."
    fi
    [ -x "$shopchest_home/bin/java" ] && [ -x "$shopchest_home/bin/javac" ] || shopchest_java_error \
        "$shopchest_override must point to a full installed Oracle JDK $shopchest_major: $shopchest_home"
    shopchest_home=$(cd "$shopchest_home" && pwd -P) || exit 1
    case "$shopchest_home" in
        *,*) shopchest_java_error 'JDK paths must not contain commas (Gradle installation list separator).' ;;
    esac
    shopchest_properties=$("$shopchest_home/bin/java" -XshowSettings:properties -version 2>&1) || shopchest_java_error \
        "Cannot run $shopchest_home/bin/java"
    shopchest_actual_major=$(printf '%s\n' "$shopchest_properties" | sed -n 's/^[[:space:]]*java.specification.version = //p')
    shopchest_vendor=$(printf '%s\n' "$shopchest_properties" | sed -n 's/^[[:space:]]*java.vendor = //p')
    shopchest_version=$(printf '%s\n' "$shopchest_properties" | sed -n 's/^[[:space:]]*java.version = //p')
    shopchest_actual_home=$(printf '%s\n' "$shopchest_properties" | sed -n 's/^[[:space:]]*java.home = //p')
    [ "$shopchest_actual_major" = "$shopchest_major" ] && [ "$shopchest_vendor" = 'Oracle Corporation' ] || shopchest_java_error \
        "$shopchest_override requires Oracle JDK $shopchest_major; found $shopchest_vendor $shopchest_version at $shopchest_home. Select a valid installed Oracle JDK explicitly."
    [ "$(cd "$shopchest_actual_home" && pwd -P)" = "$shopchest_home" ] || shopchest_java_error \
        "java.home does not match the selected installation: $shopchest_home"
    shopchest_javac=$("$shopchest_home/bin/javac" -version 2>&1) || shopchest_java_error "Cannot run $shopchest_home/bin/javac"
    case "$shopchest_javac" in
        "javac $shopchest_major"|"javac $shopchest_major."*|"javac $shopchest_major-"*) ;;
        *) shopchest_java_error "Compiler does not match Oracle JDK $shopchest_major: $shopchest_javac" ;;
    esac
    printf 'ShopChest Oracle JDK %s: %s (%s; %s)\n' "$shopchest_major" "$shopchest_home" "$shopchest_version" "$shopchest_vendor" >&2
    printf '%s\n' "$shopchest_home"
}

ONE_MB_BUILD_JAVA_HOME=$(shopchest_select_jdk 25 "${ONE_MB_BUILD_JAVA_HOME:-}" ONE_MB_BUILD_JAVA_HOME) || exit 1
ONE_MB_TEST_JAVA_HOME=$(shopchest_select_jdk 27 "${ONE_MB_TEST_JAVA_HOME:-}" ONE_MB_TEST_JAVA_HOME) || exit 1
JAVA_HOME=$ONE_MB_BUILD_JAVA_HOME
PATH=$JAVA_HOME/bin:$PATH
export ONE_MB_BUILD_JAVA_HOME ONE_MB_TEST_JAVA_HOME JAVA_HOME PATH

# CLI properties override stale user/project gradle.properties. Settings validate
# these again, including included builds, before any toolchain is resolved.
# Keep enforced options before the user's '--' end-of-options separator.
# Competing selectors have already been rejected above.
set -- \
    --dependency-verification=strict \
    "-Dorg.gradle.java.home=$ONE_MB_BUILD_JAVA_HOME" \
    '-Dorg.gradle.java.installations.auto-download=false' \
    '-Dorg.gradle.java.installations.auto-detect=false' \
    '-Dorg.gradle.java.installations.paths=' \
    '-Dorg.gradle.java.installations.fromEnv=ONE_MB_BUILD_JAVA_HOME,ONE_MB_TEST_JAVA_HOME' \
    "$@"
