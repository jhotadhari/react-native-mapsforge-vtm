# Vendored mapsforge/vtm jars, upstream master at cda63605

**Not a release.** These jars are built from the `master` branch of
[mapsforge/vtm](https://github.com/mapsforge/vtm), 13 commits after 0.31.0, at
exactly this commit (2026-12-28):

```
cda636055ab7b6b1b0a42e031a625573fc497ec2
```

There are **no patches of ours** in them.

**Why vendored:** vtm has no published artifacts since 0.31.0. The JitPack
build is broken, and upstream disabled Maven publishing after the OSSRH
end-of-life (mapsforge/vtm PR #1234) and documents `publishToMavenLocal`
instead.

**Why master and not 0.31.0:** this library needs two changes that came after
that release:

- `d2558b04`: retention limit and trim for `NativeBufferPool` (PR #1324), used by
  `setNativeBufferPoolLimit` and `trimNativeBufferPool`
- `eee92c00`: prune and clear of the in-memory tile cache (PR #1326), used by
  `pruneTileMemoryCache` and `clearTileMemoryCache`

**Build commands:**

```bash
git clone https://github.com/mapsforge/vtm.git && cd vtm
git checkout cda636055ab7b6b1b0a42e031a625573fc497ec2
# Workaround: upstream sets compileSdk 37.0, which needs the SDK platform in
# `platforms/android-37.0`. Without it, compile against an installed one:
sed -i 's/return 37.0/return 36/' build.gradle
ANDROID_HOME=<sdk> ./gradlew \
  :vtm:jar :vtm-themes:jar :vtm-android:jar :vtm-jts:jar :vtm-http:jar \
  :vtm-mvt:jar :vtm-android-mvt:jar :vtm-hillshading:jar \
  :vtm-android:nativesJar-arm64-v8a :vtm-android:nativesJar-armeabi-v7a \
  :vtm-android:nativesJar-x86 :vtm-android:nativesJar-x86_64
```

These jars were built with the workaround. With the platform installed and
without the workaround, the contents of all jars are identical.

The build writes `<module>/build/libs/*-master-SNAPSHOT*.jar`. They are copied
here with `master-SNAPSHOT` replaced by `master-cda63605`. The folder must have
the name of the core jar (`<folder>/<folder>.jar`):
`strip-vtm-classes.gradle` finds the jar that way.

The `natives-*` jars only re-pack the prebuilt `.so` files committed at
`vtm-android/natives/<abi>/lib/<abi>/libvtm-jni.so`. No NDK needed.

**mapsforge:** this commit is built against mapsforge 0.30.0, the version that
`android/build.gradle` uses. Raise both together.

**Back to published artifacts:** as soon as a vtm release that contains both
commits above (0.32.0 or later) resolves from JitPack or Maven Central, replace
the `files(...)` dependencies in `android/build.gradle` with its coordinates and
delete this folder. If that release still has no artifacts, build the jars from
its tag instead.
