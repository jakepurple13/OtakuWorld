#!/bin/sh
# The first build phase of every app target. It builds the app's Kotlin framework and, in a debug
# build, adds the app's example extension. Xcode passes in the build settings as variables.
set -e

# Set by an IDE that has built the framework already.
if [ "$OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED" = "YES" ]; then
    echo "Skipping Gradle because OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED is YES."
else
    # Xcode opened from the Dock doesn't have the shell's JAVA_HOME.
    if [ ! -x "$JAVA_HOME/bin/java" ]; then
        JAVA_HOME=$(/usr/libexec/java_home -v 21+ 2>/dev/null || true)
        studio="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
        if [ ! -x "$JAVA_HOME/bin/java" ] && [ -x "$studio/bin/java" ]; then
            JAVA_HOME=$studio
        fi
        if [ ! -x "$JAVA_HOME/bin/java" ]; then
            echo "error: No JDK 21 or newer was found. Install one, or set JAVA_HOME."
            exit 1
        fi
        export JAVA_HOME
    fi

    cd "$SRCROOT/.."
    ./gradlew ":$OTAKU_APP:ios:embedAndSignAppleFrameworkForXcode" -Potaku.includeIos=true
fi

if [ "$CONFIGURATION" = "Debug" ]; then
    # mangaworld's example is example_manga.js, and so on.
    scripts="$TARGET_BUILD_DIR/$UNLOCALIZED_RESOURCES_FOLDER_PATH/js_extensions"
    mkdir -p "$scripts"
    cp "$SRCROOT/../sharedutils/jsextensionloader/src/androidMain/res/raw/example_${OTAKU_APP%world}.js" "$scripts/"
fi
