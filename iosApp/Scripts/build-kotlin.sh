#!/bin/sh
# The first build phase of every app target. It builds the app's Kotlin framework and, in a debug
# build, adds the app's example extension. Xcode passes in the build settings as variables.
set -e

# Set by an IDE that has built the framework already.
if [ "$OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED" = "YES" ]; then
    echo "Skipping Gradle because OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED is YES."
else
    is_jdk_21() {
        [ -x "$1/bin/java" ] || return 1
        major=$("$1/bin/java" -version 2>&1 | sed -n 's/.* version "\([0-9]*\).*/\1/p' | head -n 1)
        [ "${major:-0}" -ge 21 ]
    }

    # Xcode opened from the Dock doesn't have the shell's JAVA_HOME, and the shell's may be too old.
    if ! is_jdk_21 "$JAVA_HOME"; then
        JAVA_HOME=$(/usr/libexec/java_home -v 21+ 2>/dev/null || true)
        if ! is_jdk_21 "$JAVA_HOME"; then
            JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
        fi
        if ! is_jdk_21 "$JAVA_HOME"; then
            echo "error: No JDK 21 or newer was found. Install one, or set JAVA_HOME."
            exit 1
        fi
        export JAVA_HOME
    fi

    cd "$SRCROOT/.."
    ./gradlew ":$OTAKU_APP:ios:embedAndSignAppleFrameworkForXcode" -Potaku.includeIos=true
fi

# A debug build may have left its example in the same folder, and a release must not ship it.
scripts="${TARGET_BUILD_DIR:?}/${UNLOCALIZED_RESOURCES_FOLDER_PATH:?}/js_extensions"
rm -rf "$scripts"
if [ "$CONFIGURATION" = "Debug" ]; then
    mkdir -p "$scripts"
    # mangaworld's example is example_manga.js, and so on.
    cp "$SRCROOT/../sharedutils/jsextensionloader/src/androidMain/res/raw/example_${OTAKU_APP%world}.js" "$scripts/"
fi
