# Vendored vtm jars with 3D terrain and globe

**Not a release, and not upstream.** These jars are built from the branch
`feature/terrain-next` of the fork [jhotadhari/vtm](https://github.com/jhotadhari/vtm),
which is upstream's `master` at `8f26d718` (after 0.31.0) plus 3D terrain, the
globe and a few fixes, at exactly this commit:

```
1da5fd195b57f3ce8e89a8b801aede8fa8b6bf0c
```

Terrain and globe, as they are on the branch `feature/terrain`, are offered to upstream in
https://github.com/mapsforge/vtm/discussions/1039.

**License:** vtm is under the LGPL v3 ([COPYING.LESSER](COPYING.LESSER),
[COPYING](COPYING)), with the constraints of its sections 4(d) and 4(e) waived
by its authors. These jars contain a modified version. Its source is the commit
above.

**Why vendored:** vtm has no published artifacts since 0.31.0. The JitPack
build is broken, and upstream disabled Maven publishing after the OSSRH
end-of-life (mapsforge/vtm PR #1234) and documents `publishToMavenLocal`
instead.

**Build commands** (with the SDK platform `platforms/android-37.0`, or
`compileSdk` lowered in `build.gradle`, which gives the same jars):

```bash
git clone https://github.com/jhotadhari/vtm.git && cd vtm
git checkout 1da5fd195b57f3ce8e89a8b801aede8fa8b6bf0c
ANDROID_HOME=<sdk> ./gradlew \
  :vtm:jar :vtm-themes:jar :vtm-android:jar :vtm-jts:jar :vtm-http:jar \
  :vtm-mvt:jar :vtm-android-mvt:jar :vtm-hillshading:jar \
  :vtm-android:nativesJar-arm64-v8a :vtm-android:nativesJar-armeabi-v7a \
  :vtm-android:nativesJar-x86 :vtm-android:nativesJar-x86_64
```

The build writes `<module>/build/libs/*-master-SNAPSHOT*.jar`. They are copied
here with `master-SNAPSHOT` replaced by `terrain-1da5fd19`. The folder must have
the name of the core jar (`<folder>/<folder>.jar`):
`strip-vtm-classes.gradle` finds the jar that way.

The `natives-*` jars only re-pack the prebuilt `.so` files committed at
`vtm-android/natives/<abi>/lib/<abi>/libvtm-jni.so`. No NDK needed.

**mapsforge:** this commit is built against mapsforge 0.30.0, the version that
`android/build.gradle` uses. Raise both together.

**Back to published artifacts:** when upstream has terrain and globe in a
release, or when we drop them. If vtm still publishes no artifacts then, build
the jars from its tag.
