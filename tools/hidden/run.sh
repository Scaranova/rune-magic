#!/usr/bin/env bash
# Runs a command (a Gradle runClient) with the game's window never shown and its sound off.
#   tools/hidden/run.sh ./gradlew runClient --offline -Pvfxshoot=<dir> ...
set -e
here=$(cd "$(dirname "$0")" && pwd)
if [ ! -f "$here/build/libhidden.so" ]; then
    mkdir -p "$here/build"
    jar=$(find ~/.gradle -name 'lwjgl-glfw-3.3.3-natives-linux.jar' | head -1)
    unzip -joq "$jar" linux/x64/org/lwjgl/glfw/libglfw.so -d "$here/build"
    mv "$here/build/libglfw.so" "$here/build/libglfw.so.3"
    gcc -shared -fPIC -O1 -o "$here/build/libhidden.so" "$here/hidden.c" -Wl,--no-as-needed "$here/build/libglfw.so.3" -Wl,-rpath,"$here/build" -ldl
fi
export ALSOFT_DRIVERS=null
export JAVA_TOOL_OPTIONS="-Dorg.lwjgl.glfw.libname=$here/build/libhidden.so"
exec "$@"
