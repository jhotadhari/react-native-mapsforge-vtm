# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/)
and this project adheres to [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added

- **`getMapFileInfo(mapFile)`** — the area and other header data of a `.map`
  file, without creating a layer. See
  [LayerMapsforge](docs/components/layer-mapsforge.md).
- **`isHqEnabled1ArcSec`** — shading algorithm option that allows `isHqEnabled`
  for elevation files with 1 arc second.
- **3D terrain and globe** — `terrainEnabled`, `globeEnabled`,
  `heightMultiplier`, `terrainHgtDirPath` and `onTerrainLowMemory` on
  `MapContainer`. See [MapContainer](docs/components/map-container.md).
- **`LayerScreenLine` on the ground** — with 3D terrain the line runs over
  mountains and around the globe, and is faint where it is hidden.
- **`TerrainCursor`** — lays any React content on the 3D terrain at the center
  of the map. It follows the shape of the ground without lagging behind. See
  [TerrainCursor](docs/components/terrain-cursor.md).
- **`recreateKey` of `useNativeLayerLifecycle`** — for extensions: replaces the
  native resource when what is baked into it changes, also when the last create
  failed or is still running. `create` gets `isCurrent()` and `remove` gets
  `isUnmounted()` for the callbacks. See
  [Extending](docs/advanced/extending.md).
- **`shadowedClassOrigins` for extensions** — `strip-vtm-classes.gradle` stops
  the build when an extension replaces a vtm class with a copy of another
  version, or doesn't say which version it copied.

### Changed

- **`LayerPath` is faster with many lines** — the component is memoized, lines
  are drawn in pieces of up to 100 points instead of segment by segment, and
  neighbouring lines with the same paint share a draw call. Corners within a piece are no
  longer rounded, and `dropDistance` now has an effect on them. Crossings of
  lines with the same half-transparent paint and `transparent` no longer get
  darker. Lines with
  screen-anchored points are still drawn segment by segment.
- **`LayerPath`: `onChange` no longer fires right after `onCreate`** — an
  unnecessary update was sent after each create. Updates are now only sent when
  the `coordinates` array, `paint` or `responseInclude` changed. Use `onCreate`
  for the first response. See [LayerPath](docs/components/layer-path.md).
- **Hillshading with 1 arc second** — `AdaptiveClasyHillShading` no longer
  doubles the resolution of such tiles by default, which takes a quarter of the
  memory. 3 arc second tiles are unchanged. Shading that is already in the disk
  cache stays as it was until the cache is cleared. See
  [LayerHillshading](docs/components/layer-hillshading.md).
- **Breaking for extensions: the bundled vtm is a fork** — upstream master at
  `8f26d718` with the branch `feature/terrain-next` of
  [jhotadhari/vtm](https://github.com/jhotadhari/vtm).
  Extensions that shadow `RenderBuckets` have to update their copy: symbols have
  8 instead of 6 values per vertex. Compile against the bundled jars instead of
  published artifacts, see [extending](docs/advanced/extending.md).

### Fixed

- **Spikes on thick lines** — seen from far away, a line that turns back on
  itself no longer grows long needles. Fixed in the bundled vtm.
- **`useMapEventInterval` could block the app** — when a callback took longer than
  the interval, its ticks piled up. The next one is now scheduled when the
  callback is done. Also concerns `useViewportBbox`.
- **New paths could stay in the wrong order** while the map stood still.
- **`LayerPath` could flicker when its paint or coordinates changed** — the old
  line is now replaced in one step.
- **Map handle lost after a new activity** — `createMapHandleRegistry()`:
  `unwire()` takes the handle it belongs to and then leaves a newer one wired.
  Pass it in your cleanup, otherwise the old React tree can remove the handle
  of the new one. See [createMapHandle](docs/api/create-map-handle.md).
- **Empty map after `clearTileMemoryCache` of the map handle** — the tiles were
  only loaded again when the map was moved.
- **Elevation files in zips** — altitude and 3D terrain did not find a `.hgt`
  file that was in a folder inside a zip.
- **Holes in `LayerMBTilesBitmap`** — above the last zoom level of the file the
  layer could stay empty, in parts or completely, until the map was zoomed out
  and in. The file has to name that level in its metadata (`maxzoom`).
- **`LayerScreenLine` after the GL context was lost** — its shader is created
  again.
- **`enabledZoomMin` and `enabledZoomMax` with several layers** — only the last
  layer of a type followed them, the others kept the state they had.
- **Battery: the compass stops in the background** — with a foreground service
  it went on.
- **Battery: labels of several vector maps** — with two or more `LayerMapsforge`
  with labels the map was drawn again and again while nothing moved.
- **Battery: a core that stayed busy** — when the map was not drawn, for example
  in the background, an update of a layer could run in circles until the next
  frame.
- **Battery: leaving the app while the map moves** — the movement was calculated
  again and again in the background. It ends when the app is opened again.
- **Memory: layers outside of their enabled zoom levels** no longer load tiles.
- **A new file after a failed load was ignored** — `LayerMapsforge`,
  `LayerMBTilesBitmap`, `LayerBitmapTile` and `LayerHillshading` now load a
  changed file, URL or setting also when the last attempt failed or is still
  running. `onCreate` fires for the first layer that loads; a load that was
  replaced meanwhile fires no callbacks.
- **An inline `onError` created these layers again on every render.**
- **Taps on a turned or tilted map** — paths and shapes were searched with a
  distance that shrank to almost nothing when the map was turned by 90°.
- **`computeViewportBbox` / `useViewportBbox` on a tilted map** — the box was
  too small in the distance, because perspective was left out.

## [0.11.0] - 2026-12-29

### Added

- **`setNativeBufferPoolLimit(maxBytes)` / `trimNativeBufferPool()`** — opt-in
  cap (process-wide) for vtm's `NativeBufferPool`, the GL thread's direct upload
  buffers. By default the pool is peak-hold and never shrinks; on Android those
  buffers live on the Java heap (a heap dump showed 58 MB after panning across
  regions).
- **Hillshading memory options** — opt-in `recycleEvictedBitmaps` and
  `hgtMemoryCacheMaxMb` props on `LayerHillshading`, with process-wide
  defaults through `setHillshadingMemoryDefaults()`. Evicted shading bitmaps
  are recycled right away instead of waiting for the garbage collector, and
  all tile loader threads of a layer share one cache whose limit holds. The
  default behaviour is unchanged.
- **Map-level tile memory cache commands** — `pruneTileMemoryCache(maxTiles)`
  and `clearTileMemoryCache()` on `useMap()` / the map handle: prune all
  tile layers' in-memory tile caches down to a per-layer budget (tiles
  farthest from the current map position are evicted first) or clear them
  entirely. On-disk caches (mapsforge files, mbtiles, hillshading,
  downloaded raster tiles) are untouched.
- **Layer-level tile memory cache commands** — `pruneTileMemoryCache` and
  `clearTileMemoryCache` on the `LayerMapsforge`, `LayerMBTilesBitmap`,
  `LayerBitmapTile`, and `LayerHillshading` modules (params:
  `nativeNodeHandle`, `uuid`, and `maxTiles` for prune).
- **`interpolateMissing` / `interpolateMaxGapMeters` on
  `enrichCoordinatesWithElevation`** — interpolate missing elevations
  (no-data tiles, void pixels) from neighbouring valid elevations:
  linear along-track interpolation for bounded runs, carry-nearest at
  track ends, with an optional anchor-gap distance cap.
- **`setCorrectTextPacking`** — new `CanvasAdapter` TurboModule method bridging
  `org.oscim.backend.CanvasAdapter.correctTextPacking`. The fix is enabled by
  default, pass `false` to turn it off.
- **`compassEnabled` / `onDeviceAzimuth` on `MapContainer`** — the direction
  the device faces, in whole degrees clockwise from magnetic north, from the
  rotation-vector sensor. Devices without that sensor send no events.
- **`rotation` in the `Marker` paint** — rotates the marker symbol clockwise
  about its center, in degrees relative to a north-up map.
- **`LayerScreenLine`** — a polyline rebuilt natively on the GL thread
  every rendered frame from the frame's own sync viewport
  (`ScreenLineRenderer`): screen-anchored points (`['50%', '50%']`,
  `['100dp', '24dp']`, `{ x, y, unit }`) track the screen with **zero
  latency** — no worker thread, no spatial index, no bridge crossings,
  bearing/tilt-correct. The zero-lag sibling of `LayerPath` (whose
  anchored points recompile asynchronously and trail by 1–2 frames) for
  lines that must stay glued to the viewport while panning.
- **Screen-anchored points on `LayerPath` and `Marker`** — any element of
  `LayerPath`'s `coordinates` (or a `Marker`'s `position`) may be a
  screen-anchored point (`['50%', '50%']`, `['100dp', '24dp']`, or
  `{ x, y, unit }`) instead of a geographic tuple. The Java side re-resolves
  the geographic coordinate on **every map movement** (a per-frame map event
  listener, bound only while anchored geometry exists and independent of
  `emitsMapUpdateEvents`) — the pinned point stays glued to its screen
  position during pan/zoom/rotate with zero bridge crossings.
- **`LayerLabel`** — a text label rendered into the map itself (native
  bitmap layer at a screen position): pixel-perfect alignment with
  map-rendered geometry, no overlay lag, text center-aligned. With
  `followPosition`, the Java side re-positions the label per frame so it
  rides the line's axis through the screen anchor and that point — always
  placed beyond the anchor, away from the follow point, at `offsetDp`,
  hidden when closer than ~5dp. Taps land in the map's hit aggregation
  (`manager: 'labels'`).
- **`textureFilePath` on `LayerPath` paint** — repeating line texture (PNG from
  Android assets) following the path direction; `stipple` sets the repeat period,
  `stippleColor` tints it, `transparent` blends gaps over the map. Known
  limitations (engine-level): the pattern phase quantizes at very low zoom and
  re-anchors during pan.
- **Dual GNSS position streams** — the listener now registers with raw
  parameters and delivers two streams: `onGnssLive` fires on every fix
  (~1 Hz, guarded only against garbage accuracy — the weaker of a 100 m cap
  and the recording accuracy threshold) for live position UI, while
  `onGnssPosition` fires only on recording-qualifying positions gated
  natively by `minDistanceMeters`/`minTimeSec`/`minAccuracyMeters` (the
  gate previously applied by `requestLocationUpdates`, now internal). The
  live stream no longer thins to the recording cadence at low speeds. Both
  payloads include `gnssAltitude` — the raw GNSS altitude (independent of
  the filter's `altitudeSource`) alongside the resolved `altitude` — so
  consumers can display the raw fix while recording still stores the DEM
  value.
- **`elevationSource` in the GNSS payloads** — both `onGnssLive` and
  `onGnssPosition` now carry which source actually resolved `altitude`
  (`'dem'`, `'gnss'`, or `'none'`), so track recording can persist
  per-point altitude provenance.
- **`GnssModule` — application-scoped GNSS listener** — GNSS moves from the
  map view to a TurboModule (`setFilter(filter|null)` + `setHgtDirPath`,
  device events `onGnssLive`/`onGnssPosition`, same payload shape). The
  listener survives the map surface, enabling background track recording
  while the activity is swiped away. It replaces the GNSS props of
  `MapContainer`, see *Removed*.
- **`setSceneMutationTrace(enabled)`** — debug aid: logs every change of the
  layer scene with a short stack. Off by default.

### Changed

- **vtm bumped from 0.29.0 to upstream `master` (`cda63605`, after 0.31.0),
  mapsforge from 0.29.0 to 0.30.0** — vtm has no published artifacts since
  0.31.0: the JitPack build is broken and Maven publishing was disabled after
  the OSSRH end-of-life. The jars are now part of this package, under
  `android/libs/vtm-master-cda63605/`. They are built from upstream without
  patches. This version of vtm simplifies the geometry of mapsforge maps, no
  longer cuts off text labels (mapsforge/vtm PR #1314) and has updated themes.
- **Breaking for extensions: vtm must be `compileOnly`** — an extension that
  declares `com.github.mapsforge.vtm:*` as `implementation` or `runtimeOnly`
  brings vtm into the app a second time, and the build fails with duplicate
  classes.
- **`cacheSize` is a real limit now** for the disk cache of `LayerHillshading`
  (default 64 MB) and `LayerMBTilesBitmap`. vtm ignored it and the cache grew
  without bound. The tiles not used for the longest time are deleted in the
  background.
- **ElevationReader memory** — HGT tiles are now memory-mapped read-only
  (pre-faulted on the preload thread) instead of being read into
  `short[1201][1201]` via a doubling buffer ladder (~12–14 MB transient per
  load, ~58 MB retained for 10 tiles × 2 readers). `content://` DEM files are
  mapped through their file descriptor when possible, otherwise read once into
  a flat `short[]` (12 MB Java-heap budget). The preload executor is now a
  single shared thread, and a preload that hits `OutOfMemoryError` is treated
  as a cache miss. Interpolation results are unchanged.
- **`enrichCoordinatesWithElevation`** processes tiles in batches (new
  `batchSize` option, default 4) and raises the native cache capacity only to
  `min(maxCacheCapacity, batchSize + 10)` instead of the whole window
  (default 50). Aborting during the fence no longer stamps fallbacks on the
  current batch.

### Removed

- **`gnssFilter` and `onGnssPosition` props of `MapContainer`** (breaking) —
  call `GnssModule.setFilter(filter)` instead, and listen to the device event
  `onGnssPosition` with `DeviceEventEmitter`. The payload is the event itself,
  not `event.nativeEvent`. The listener keeps running when the map unmounts:
  stop it with `GnssModule.setFilter(null)`. Altitudes from DEM files need
  `GnssModule.setHgtDirPath(path)`. See `docs/api/gnss.md`.

### Fixed

- **Removed tile layers were never released** — removing a `LayerMapsforge`,
  `LayerBitmapTile` or `LayerHillshading` (e.g. toggling its visibility) left
  its four tile loader threads running, which kept the layer's tiles and GL
  buffers in memory (about 67 MB per toggle of a mapsforge layer, measured on
  a Pixel 6 Pro) and its disk cache open. The render theme's pattern textures
  and the label layer's text textures leaked as well. All of it is now released
  once the loader threads ended, for `LayerMBTilesBitmap` too. When the whole
  map is destroyed, the disk caches of its layers are closed as well.
- **Nothing was released when Android destroyed the activity** — the cleanup of
  the map only ran when `MapContainer` was unmounted. When the activity was
  destroyed while the process went on, e.g. during background recording, every
  reopening left a complete map behind: layers, disk caches, elevation tiles
  and the activity itself.
- **Crash on unmounting `MapContainer` in apps without
  `react-native-reanimated`** — a native method that doesn't exist there was
  called.
- **Patterned path styles rendered at half the solid width** — the engine's
  `LineTexBucket` computes the extrusion width as `width / s` (`s = 4` for
  vector layers) while solid `LineBucket`s use `width / sqrt(div)` (`div = 4`),
  so textured/stippled `LayerPath` styles drew at half the strokeWidth of solid
  lines. The bridge now doubles the strokeWidth for patterned styles so both
  render identically (factor is zoom-invariant; solid styles unchanged).
- **Patterned path styles restarted at every segment** — textured/stippled
  `LayerPath` entries were drawn as one drawable per segment and the engine
  resets the pattern length per drawable; at low zoom segments shorter than
  the pattern period crumbled into fragments. Patterned entries now render
  as a single drawable spanning the whole polyline, keeping the pattern
  phase continuous at every zoom (solid styles are unchanged).
- **Live path flicker on append** — `PathLayerManager.updateEntry` tore down and rebuilt
  every `LineDrawable` of a path on each update. Coordinates that only extend the
  previous ones (same prefix) now append just the new segment drawables and reuse the
  entry's last style — live paths (e.g. track recording) grow without the
  remove/redraw flicker. `LayerPath` only sends `paint` when it changed, enabling the
  native append-only fast path; a paint change still triggers a full redraw.
- **Teardown-race command failures are silent** — layer/map commands dispatched while
  the map view is being destroyed now reject with the `MAP_VIEW_GONE` code and
  `reportNativeError` swallows teardown-shaped rejections (`console.debug` only, no
  `onError`), including RN placeholder-message and payload-free rejections. Dev logs,
  LogBox and user-facing toasts stay clean across Activity destroys/recreates.
- **NPE in `LayerMBTilesBitmap.removeLayer`** — `layerHelper.getLayers()` returns null
  once the map view is destroyed; the unchecked dereference threw inside the
  `@ReactMethod` during teardown (surfaced as "Exception in HostFunction" rejections).
  The module no longer does this lookup.
- **Damaged hillshading tiles stayed in the disk cache** — a tile whose
  shading or cache write threw an error was cached as if it were complete, and
  came back with a seam or a hole on every later visit. Such tiles are no
  longer cached. Caches written by earlier versions may contain them, so the
  disk caches of `LayerHillshading` and `LayerMBTilesBitmap` are discarded once
  and fill up again.
- **Map layers were synchronized without need** — updating the coordinates of
  a `LayerPath` or moving a `Marker` no longer triggers a layer sync, and
  `useSceneBusy` no longer flickers with every GNSS position.
- **Shadowed-class stripping for vendored jars** — `strip-vtm-classes.gradle`
  now detects the vtm JARs vendored under `android/libs/<version>/`, patches
  them at configuration time (before AGP fingerprints the
  desugar/mergeExtDex file inputs) with a `.orig` backup restored at build
  end, and wires the strip task ahead of `desugar*FileDependencies`/
  `mergeExtDex*`. Release builds of apps with shadowing extensions no longer
  fail with "Type X is defined multiple times" from stale external-libs dex
  output.

## [0.10.0] - 2026-10-22

### Added

- **`labelsOrder` prop on `LayerMapsforge`** — renders the labels sub-layer inside its
  own `ReindexScope` with the given order, so labels can be lifted above overlays drawn
  on top of the map layer (e.g. route lines) while the map layer itself stays in place.
  Undefined (default) keeps labels in the component's own scope.
- **`MarkerEvent.position`** — marker gesture and trigger events carry the
  marker's `[lng, lat]` position.
- **Map-level tap/long-press hit aggregation** — `HitTestLayer` (lowest
  layer index) collects hits from ALL layer managers into
  `onTap`/`onLongPress` (`hits` field); `LayerManager.hitTestAll` uses a
  lazily-built JTS `STRtree` over entry envelopes for O(log n + k) taps.
  Replaces `GestureLayer`; never consumes, so per-layer events keep
  working.

### Fixed

- **Marker hit-tests always missed** — the default `Viewport.toScreenPoint`
  overload is center-relative; marker hit-testing now uses absolute
  coordinates plus a 30 dp anchor-distance fallback (programmatic trigger
  path fixed too).
- **Crash on startup map-remount race** — `MapsforgeVtmView` could dereference a
  destroyed `MapFragment`: `destroy()` now cancels the one-shot layout runnable posted
  by `createFragment()` and removes the layout-change listener from `setupLayout()`,
  and `manuallyLayoutChildren()` null-guards the fragment. A React drop of the map
  view right after mount (e.g. settings restore toggling the container) no longer
  crashes with a `NullPointerException` on `fixViewLayoutSize()`.

## [0.9.1] - 2026-09-30

### Fixed

- **Zombie path entries under rapid run re-keys** — `useNativeLayerLifecycle` now guards
  create resolutions with a monotonic generation counter: a stale in-flight create resolution
  self-removes its native resource instead of clobbering the tracked uuid (which orphaned the
  newest entry and left it rendering as a zombie line).
- **Empty fragment layers lingering on the map** — `LayerManager` prunes a fragment's shared
  layer from the map when its last entry is removed (`PathLayerManager` and
  `ShapeLayerManager` opt in), so leaked drawables can no longer render as zombies until
  teardown.

## [0.9.0] - 2026-09-24

### Added

- **Scene-based layer ordering** — the cursor-chain / `LayerOrderRegistry` architecture is replaced by a scene model: `LayerScene` (single source of truth, commit-phase mutations, immutable `plan()`) + `SceneSync` (debounced walk + single-flight `reorderLayers`/`applyEntryPriorities`). Order is a function of committed state, derived from an anchor walk over the committed view tree.
- **`LayerStackController`** — native absolute-plan applier (`MapMutationQueue`-serialized) with a post-apply self-check surfaced in `getDebugLayerDump()` (`appliedMatchesExpected`, `expectedUuids`, `appliedUuids`, `notInPlanCount`).
- **Deterministic fragment keys** — `frag:<owner>:<type>` (SharedLayer/LayerMarker) and `run:<anchor>` (implicit type-runs).
- **`useSceneBusy()`** — reactive hook (exported) signalling that the layer-scene presenter has pending/in-flight ordering work (walk, sync, entry-priority commits, or unapplied mutations). Consumers can wire it to a loading indicator; re-renders only on true↔false transitions.
- **`SceneSync.subscribeBusy()` / `isBusy()`** — busy subscription for the scene presenter.
- **Shared-layer extension hooks** — `useSceneFragmentUuid` (standalone type-run fragment key), `useSceneFragmentReady` (grouped-entry readiness gate), and the `fragmentUuidFor` / `runUuidFor` deterministic identity builders, exported for third-party shared-fragment layer types.
- **`updateLayers` batch API** — `LayerPath` geometry/paint updates collapse into one native `updateLayers` call per frame (per-entry `updateCoordinates` batching), removing the per-line bridge churn on bulk re-render (e.g. zoom re-simplification).

### Changed

- **Fragment UUID scheme** — shared-layer fragment UUIDs changed from `__vtm_shared_<type>__<index>` to `frag:<owner>:<type>` / `run:<anchor>`. Any code keying on the old strings must update.
- **Create-phase performance** — `planWithResolved` is now memoized per fragment/type-run, and `LayerScene` batches listener notification into one microtask flush, collapsing the many-entry create phase from O(N²) to ~O(N log N).

### Removed

- **`useLayerOrder` / `createLayerOrderRegistry` / `LayerOrderRegistry`** — replaced by `useLayerAnchor`, `useLayerEntry`, `useSceneUuidBinding`, `LayerScene`, and `SceneSync` (all exported from `src/index.tsx`).
- **Create-time `positionIndex`** — the `positionIndex` param is no longer sent to native `createLayer`/`createMarker`. Within-fragment order is now applied via `applyEntryPriorities` using sparse priorities from `PriorityAllocator`.
- **Synchronous `LayerHelper.addLayer` / `removeLayer`** — deleted; use `addLayerAsync` / `removeLayerAsync` (the only layer-mutation API).
- **`SceneCommand` / `commandLog()`** — the replayable command log was removed; `LayerScene.version()` is the mutation signal.

## [0.8.3] - 2026-08-09

### Fixed

- **Yalc self-reference** — `package.json` accidentally included `"react-native-mapsforge-vtm": "file:.yalc/..."` as a dependency of itself, making the npm tarball unresolvable. Self-reference removed and library unregistered from its own yalc installations.

## [0.8.2] - 2026-08-09

### Changed

- **`useNativeLayerLifecycle`** — calls `registry.markNativeDirty()` after every `createLayer`/`removeLayer` resolution.

### Fixed

- **`reorderMinimalMoves` — first-element insertion before vtm-internal layers.** When the first element of `orderedLayers` is not in the LIS and `afterLayer` is null, the code previously inserted at index `0` — before vtm-internal layers (GestureLayer, EventLayer). Now scans for the first JS-managed layer and inserts before it.
- **Concurrent `reorderLayers` calls** — `flush()` now uses an `isReordering` flag to serialize async `reorderLayers` calls, preventing overlapping snapshot subtractions that could produce negative `nativeDirtyCount` values or out-of-order `.then()` callbacks overwriting `lastAppliedUuids`.
- **ReindexScope** — Phase 2 sentinel placement now uses priority-based ordering (matching Phase 1), and `scheduleSync` is always called after a children → sentinel transition.
- **Layer‑order drift after native create/remove** — `flush()` hardened against failed `reorderLayers` calls (flags now set in `.then()`) and native z‑order drift from create/remove within unchanged SharedLayer fragments (`nativeDirtyCount` counter, `useLayerOrder` guard updated).

## [0.8.1] - 2026-08-08

### Removed

- **`LineBucket.java` + `RenderBuckets.java`** — redundant source copies
  that duplicated classes already present in the vtm 0.29.0 JAR. They were
  added as a workaround for a claimed "D8 drops them" behavior that was
  actually a stale-build artifact. On clean builds (verified with a wiped
  Gradle cache) the JAR's classes reach the APK correctly without the
  source copies. Removing them eliminates the duplicate-class potential
  for apps that use the library without an extension.

### Fixed

- **`strip-vtm-classes.gradle` — JAR paths captured too early on CI.** On a
  fresh Gradle cache (CI), the vtm JAR hasn't been downloaded yet during
  Gradle's configuration phase (`projectsEvaluated`), so the cache walk
  returned an empty set and the strip task skipped patching. The unpatched
  JAR's `LineBucket`/`RenderBuckets` then collided with the extension's
  shadowed copies at DEX merge (`Type X is defined multiple times`). The
  fix moves JAR resolution into the task's `doFirst` using a **detached
  configuration** that forces the download at execution time, after
  dependency resolution is complete.
- **`strip-vtm-classes.gradle` — hardcoded vtm version.** The script no
  longer hardcodes `0.29.0`. It auto-detects the version from the core
  library's declared dependencies. Warns if an extension's `compileOnly`
  vtm version differs from the library's `implementation` version.
- **`strip-vtm-classes.gradle` — broken `buildFinished` JAR restoration.**
  The post-build JAR restore handler now reads the lazily-resolved paths
  and is guarded against the task being skipped (no shadowed classes).

## [0.8.0] - 2026-08-07

This release is a complete rewrite of the library against the **React Native New Architecture**
(Fabric + TurboModules). Every component, hook, and native module has been rebuilt from the
ground up. The new design replaces the old bridge-based `NativeModules` + `NativeEventEmitter`
pattern with codegen-generated Fabric components and TurboModules, context-driven layer ordering
instead of `cloneElement` prop injection, and a serialized UI-thread mutation queue that
eliminates the threading races of the old architecture.

Performance is dramatically improved: shared-layer batching collapses hundreds of paths or
markers into a single GPU draw call, marker creation uses batch bridge calls (N markers in
one round-trip), and the new native shared-value bridge delivers map position updates at a true
60 fps with zero JavaScript bridge crossings. The API surface has been streamlined — imperative
map control lives in the `useMap()` hook, map events arrive as direct Fabric props, and a new
`react-native-mapsforge-vtm/reanimated` subpackage provides worklet-based overlay positioning.

### Added

- **React Native New Architecture** — full Fabric + TurboModules support. The library now requires
  React Native 0.76+ with the New Architecture enabled.
- **`LayerPathJts`** — dedicated-layer JTS path component. One native layer per JS component for
  guaranteed render order, with `addGreatCircle()` for great-circle arcs, built-in
  Douglas-Peucker generalization via `Style.generalization`, JTS `LineString` input, and
  per-layer gesture hit-testing (`onPress`, `onLongPress`, `onDoubleTap`).
- **`LayerShape`** — geometric shape overlays. Draw JTS polygons (with holes), circles (center +
  radius in km), rectangles, hexagons, and points with full `GeometryStyleJts` styling (fill,
  stroke, transparency, stipple) and gesture callbacks.
- **`SharedLayer`** — explicit shared-layer grouping component. Collapses multiple `LayerPath` or
  `Marker` children into one native draw call for maximum performance at scale.
- **`ReindexScope`** — sentinel-based render-order placeholders. Ensures async children (lazy-loaded
  markers, data-driven paths) insert at the correct position in the layer stack, preserving the
  invariant that native layer rendering strictly follows React component tree order.
- **`useMap()` hook** — unified imperative map control. Provides `animateTo()`, `getPosition()`,
  `fitBounds()`, `triggerEvent()` (per-layer), and `getDebugLayerDump()` for introspection.
  Replaces the old `MapContainer` ref methods.
- **`useMapPosition()`** from `react-native-mapsforge-vtm/reanimated` — 60 fps shared-value map
  position tracking. Returns reanimated `SharedValue`s for center, zoom, bearing, and tilt that
  update on every render-thread frame. Worklet consumers read with zero bridge crossings.
- **`useMapOverlay()`** from `react-native-mapsforge-vtm/reanimated` — worklet-based Mercator
  projection. Converts lat/lng coordinates to screen positions on the UI thread for smooth
  overlay animations. Includes `toScreenPosition()` and `fromScreenPosition()` utilities.
- **Native shared-value bridge** — bypasses the JavaScript bridge entirely. vtm's render thread
  writes position data directly into C++ `Synchronizable` primitives via `MapPositionWriter`;
  a worklet poller reads them each frame and updates standard `SharedValue` objects. Zero
  bridge crossings at every stage.
- **`MapHandleContext` + `useLayerOrder()`** — context-driven layer ordering. Each layer component
  registers its position via a stable render-order cursor, debouncing a single native
  `reorderLayers` call when the resolved order changes. Replaces the old `cloneElement` /
  static `isMapLayer` tree walk.
- **`useNativeLayerLifecycle()`** — unified create/remove lifecycle. Tracks a `null → false → uuid`
  state machine for every layer component, with centralized `reportNativeError()` and teardown
  race protection via `mountedRef`.
- **Extension points** — `MapHandleContext`, `createLayerOrderRegistry`, `useLayerOrder`,
  `useNativeLayerLifecycle`, and their types are exported as a stable public API for building
  third-party layer-type libraries (e.g. `react-native-mapsforge-vtm-ext-grib`).
- **`ext-plan` skill** — interactive scaffolding for extension libraries. Walks through
  architectural decisions (JS-only, TurboModule, or vtm-shadowing patterns) and generates a
  plan file plus scaffolded repo.
- **`CanvasAdapterModule`** — global scale control. Set `lineScale`, `textScale`, and `symbolScale`
  for all mapsforge layers across all `MapContainer` instances (must be called before the first
  map initializes).
- **Batch marker creation** — `createMarkers()` sends N markers in a single bridge call via
  `MarkerBatchQueue`, dramatically reducing latency for large marker sets.
- **`MapMutationQueue`** — serialized UI-thread layer mutation queue. All `layers().add/remove`
  and the batch-level `updateMap()` flow through a single `flush()` call on the Main Looper,
  eliminating the threading races of the old ad-hoc approach.
- **`ElevationReader` / `getAltitudeAtPosition()`** — thin, non-blocking elevation API. Multithreaded
  HGT file loading with interpolation support (3 arc-second DEMs). Replaces the old `HgtReader`
  with its callback-heavy view props.
- **`getDebugLayerDump()`** — layer introspection. Returns a structured snapshot of every native
  layer's fragment UUIDs, position indices, and type for debugging render-order issues.
- **`useLayerDebugInfo()` / `LayerDebugTree`** — debug visualization components for inspecting
  the live layer tree in development.
- **Flex layout support** — `MapContainer` now accepts `flex: 1` and falls back to measured view
  dimensions when no explicit `width`/`height` is set.
- **Bearing and tilt** — included in map position data, overlay projection, and map events.
- **`RenderThemeMenuLoader`** — parses `<stylemenu>` from render-theme XML for
  `useRenderStyleOptions()`.
- **Trailing-edge flush** — map position events fire at the render thread's native frame rate
  (~60 fps) with a trailing-edge guarantee (the latest position is always delivered).
- **Comprehensive documentation** — rewritten README, new `docs/advanced/extending.md`,
  `docs/advanced/performance.md` and inline code comments.
- **`FixedWindowRateLimiter`** — throttles native map-event emission to avoid flooding the
  Fabric event channel.

### Changed

- **Breaking:** Complete rewrite against React Native New Architecture. The library requires
  React Native 0.76+ with `newArchEnabled=true`. The old bridge-based architecture is no
  longer supported.
- **Breaking:** Layer ordering uses context-based `MapHandleContext` + `useLayerOrder` instead
  of `cloneElement` prop injection. The `reactTreeIndex` prop is gone — ordering follows
  React component tree position automatically.
- **Breaking:** Map events delivered as direct Fabric event props on `MapContainer`
  (`onMapUpdate`, `onTap`, `onLongPress`, `onPause`, `onResume`) instead of a global
  `NativeEventEmitter`. Each `MapContainer` receives only its own events.
- **Breaking:** `useMapEvents()` hook removed. Use the `onMapUpdate` prop on `MapContainer`
  for callback-based consumption, or `useMapPosition()` from the reanimated subpackage for
  shared-value consumption.
- **Breaking:** `useMapLayersCreated()` hook removed. Extension authors should use
  `useNativeLayerLifecycle()` instead.
- **Breaking:** `usePromiseQueueState()`, `promiseQueue`, `usePrevious()`, and `useRefState()`
  removed — these were internal implementation details never intended as public API.
- **Breaking:** `onMapEvent` prop renamed to `onMapUpdate`.
- **Breaking:** `mapUpdateInterval` prop removed. Events now fire at the render thread's
  native frame rate (~60 fps) with trailing-edge flush.
- **Breaking:** `responseInclude` prop removed. The event shape is now fixed and simplified.
- **Breaking:** `emitsMapEvents` prop removed — map events always emit.
- **Breaking:** `emitsHardwareKeyUp` / `onHardwareKeyUp` props removed. Hardware key handling
  is no longer built into the map view.
- **Breaking:** `nativeMapModules` export removed. TurboModule specs are internal; the public
  API is the React components, hooks, and types exported from the main entry point.
- **Breaking:** HGT/altitude API redesigned. The old `HgtReader` with its `hgtFileInfoPurgeThreshold`
  and `hgtInterpolation` view props is replaced by the thin `ElevationReader` + imperative
  `getAltitudeAtPosition()` method on `useMap()`.
- **Breaking:** `setToBounds()` moved to `useMap().fitBounds()`.
- **Breaking:** `triggerEvent()` moved to per-layer dispatch via `useMap()`.
- **Breaking:** Zoom level types changed from `Int32` to `Double`/`Float` throughout the
  native layer, enabling fractional zoom support.
- **Breaking:** `LayerPath` `simplificationTolerance` prop replaced by external `simplify`
  library usage (apply simplification to your coordinate arrays before passing them in).
- `LayerPath` now uses a shared `VectorLayer` architecture — many JS `LayerPath` components
  (or paths inside a `SharedLayer`) collapse into one native layer, with per-drawable
  priority for ordering. At the JS level the API is identical.
- `LayerMarker` / `Marker` now use a shared `ItemizedLayer` with sorted insertion by
  position index. The JS API is unchanged.
- Path rendering uses `PathLayer` (custom vtm layer subclass) with per-drawable priority
  for correct ordering within the shared layer.
- Threading model: all layer mutations (add, remove, reorder) are serialized through
  `MapMutationQueue.flush()` on the UI thread. `scheduleUpdate()` coalesces per-entry
  `updateMap()` calls via `AtomicBoolean` CAS + `Handler.post`.
- Example app completely rewritten with 10+ focused examples (basic, mapsforge, hillshading,
  mbtiles-bitmap, scalebar, trigger, many-layers, multi-map, reanimated-overlay,
  layer-order-verification) and a new picker-based navigation UI.
- Build tooling: uses `bob build` for codegen + TypeScript compilation. ESLint flat config
  (`eslint.config.mjs`). Prettier for formatting.
- Remaining dependencies updated where compatible (see TODO.md item 1 for details).

### Removed

- **`LayerPathSlopeGradient`** — the slope-gradient path rendering component.
- **GPX-file loading** — the bundled `DummyContent.java` GPX parser and example `.gpx`
  assets. GPX parsing is an application concern; pass parsed coordinates to `LayerPath`
  or `LayerPathJts` directly.
- **`useMapEvents()` hook** — replaced by the `onMapUpdate` Fabric event prop and
  `useMapPosition()` shared values.
- **`useMapLayersCreated()` hook** — replaced by `useNativeLayerLifecycle()`.
- **`usePromiseQueueState()` / `promiseQueue`** — internal implementation detail, no
  longer exposed.
- **`usePrevious()` / `useRefState()`** — internal utility hooks, no longer exposed.
- **`nativeMapModules` export** — the old barrel export for `NativeModules` references.
  TurboModule specs are codegen-internal.
- **`constants.ts` / `utils.ts`** — unused after the rewrite.
- **`HardwareKeyListener`** — volume-key event handling removed from the map view.
- **`MapsforgeVtmPackage`** (old bridge package) — replaced by `MapsforgeVtmViewPackage`
  (Fabric).
- **`HandleGroupLayerZoomBounds` / `HandleLayerZoomBounds`** — replaced by
  `LayerZoomBoundsHelper`.
- **`Coordinate.java` / `Gradient.java`** — legacy helper classes from the old bridge
  architecture.
- **`mapUpdateInterval` prop** — events always fire at the render thread's native rate.
- **`responseInclude` prop** — event shape is now fixed.
- **`emitsMapEvents` / `emitsHardwareKeyUp` / `onHardwareKeyUp` props** — removed.
- **`setToBounds()` ref method** — use `useMap().fitBounds()` instead.

## [0.7.0] - 2025-04-05

This release contains love for elevation data <3

### Added

- All new *Clear Asymmetry* shading algorithms are implemented as options for `LayerHillshading` (thank you @Sublimis to create them and implement them to `mapsforge`, so I can use theme here):
    - [`AdaptiveClasyHillShading`](https://github.com/mapsforge/mapsforge/blob/master/mapsforge-map/src/main/java/org/mapsforge/map/layer/hills/AdaptiveClasyHillShading.java)
  	- [`StandardClasyHillShading`](https://github.com/mapsforge/mapsforge/blob/master/mapsforge-map/src/main/java/org/mapsforge/map/layer/hills/StandardClasyHillShading.java)
  	- [`SimpleClasyHillShading`](https://github.com/mapsforge/mapsforge/blob/master/mapsforge-map/src/main/java/org/mapsforge/map/layer/hills/SimpleClasyHillShading.java)
  	- [`HalfResClasyHillShading`](https://github.com/mapsforge/mapsforge/blob/master/mapsforge-map/src/main/java/org/mapsforge/map/layer/hills/HalfResClasyHillShading.java)
  	- [`HiResClasyHillShading`](https://github.com/mapsforge/mapsforge/blob/master/mapsforge-map/src/main/java/org/mapsforge/map/layer/hills/HiResClasyHillShading.java)

### Changed

- Update dependencies; Update dependency `com.github.mapsforge.vtm` to version `0.25.0`.
- The java side of the `LayerHillshading` component is entirely new. Now the component is using the new [`vtm-hillshading module`](https://github.com/mapsforge/vtm/pull/1189), implemented in `com.github.mapsforge.vtm` version `0.25.0`. Thank you @devemux86! It's much faster, stable and the generated tiles are more accurate.
- Change the cache filename for `LayerHillshading`: Remove dots and dashes. That makes previous caches obsolete.
- Add props to `MapContainer` component:
  	- `hgtInterpolation` whether to interpolate elevation or not.
  	- `hgtFileInfoPurgeThreshold` how many neighboring DEMs should be kept in memory.
- Change `HgtReader` class (to retrieve altitude at certain coordinates):
  	- Better performance. It's multithreaded now and loading new DEM (hgt) files into memory doesn't block the ui thread anymore.
  	- Added support for interpolation. The code for interpolation is copied from [JOSM Elevation Plugin by Harald Hetzner](https://github.com/hhtznr/JOSM-Elevation-Plugin/tree/main), thank you @hhtznr!.
  	- For now the `HgtReader` only supports DEMs with a resolution of 3 arc seconds. Instead of fixing this issue, I will wait that this feature will be implemented properly into mapsforge, see [#1621
  ](https://github.com/mapsforge/mapsforge/issues/1621).

### Removed

- Remove built in themes `MOTORIDER_DARK` and `OSMAGRAY`. Because they are not existing anymore in latest version of `com.github.mapsforge.vtm`.

## [0.6.0] - 2025-03-26

### Added

- New props for `LayerMapsforge`: `hasBuildings` and `hasLabels`.
- New prop for `LayerBitmapTile`: `alpha` to control opacity.
- `CanvasAdapterModule` to control `lineScale`, `textScale` and `symbolScale` of all mapsforge layers of all `MapContainer`. The methods have to be called before the first `MapContainer` is initialized.

### Changed

- Individual cache dirs for `LayerHillshading`. Added props:
    - `cacheDirBase` defaults to `/`. If `/`, java will fallback to app internal cache dir.
    - `cacheDirChild` defaults to ``. If ``, will fallback to cache dbname.
- Individual cache dirs for `LayerBitmapTile`. Added props:
    - `cacheDirBase` defaults to `/`. If `/`, java will fallback to app internal cache dir.
    - `cacheDirChild` defaults to ``. If ``, will fallback to slugify url.

## [0.5.3] - 2025-03-19

### Added

- Add prop `hgtReadFileRate` to `MapContainerModule`. To control `HgtReader` read file throttle rate.

### Changed

- `HgtReader`: Purge hgt file data if not neighbors.

### Fixed

- `LayerHillshading`: Should update on `magnitude` or `cacheSize` changes.
- `LayerBitmapTile`: property `cacheSize` was not working.
- Missing export `useMapLayersCreated`.

## [0.5.2] - 2024-12-29

### Added

- prop `onHardwareKeyUp` to `MapContainer` component. Function that gets called when certain hardware keys are pressed.
- prop `emitsHardwareKeyUp` to `MapContainer` component. Defines which hardware key events are consumed (keycodes: `KEYCODE_VOLUME_UP` or `KEYCODE_VOLUME_DOWN`). If they are consumed, these events don't bubble, `onHardwareKeyUp` js event is triggers and `MapContainer:onHardwareKeyUp` function is called.

### Changed

- Make all `MapEventResponse` properties optional.

### Fixed

- `HardwareKeyListener` consumes all key events and prevents bubbling, breaks all key events. Now it only consumes the event if prop `emitsHardwareKeyUp` contains event keycode (`KEYCODE_VOLUME_UP` or `KEYCODE_VOLUME_DOWN`).
- Missing type exports: `XmlRenderTheme`, `RenderStyleOptionsCollection`.

## [0.5.1] - 2024-11-16

### Fixed

- `LayerMBTilesBitmap` `NullPointerException`. `dataSource.getBounds()` might be null.

## [0.5.0] - 2024-11-14

### Changed

- Changed export of nativeModules. They are exported directly, not bundled as a `nativeModules` object anymore.

### Fixed

- Types export

## [0.4.0] - 2024-11-14

### Added

- Added prop `onMapEvent` to `MapContainer` component. It listens to the same event like the `useMapEvents` hook.
- Added props `enabledZoomMin` and `enabledZoomMax` to all base layer components (`LayerBitmapTile`, `LayerHillshading`, `LayerMBTilesBitmap` and `LayerMapsforge`).

### Changed

- Added prop `emitsMapEvents` to `MapContainer` component. If `false`, the map won't emit any mapEvents and the `onMapEvent` or `useMapEvents` are useless. If `undefined`|`null` it will be `true` if `onMapEvent` prop is set. **If you want to use the `useMapEvents` hook, you have to set `emitsMapEvents` to `true`!**
- Renamed type `mapEvent` to `MapEventResponse`.
- Renamed `minZoom`|`MaxZoom` to `zoomMin`|`zoomMax` and `setMinZoom`|`setMaxZoom` to `setZoomMin`|`setZoomMax`. It was not consistent, both naming were used by different components.

## [0.3.0] - 2024-11-06

Path improvements

### Added

- Gesture events for both Path layers. Added props: `onPress`, `onLongPress` and `onDoubleTap`.
- Trigger event at any point at the map, for both Path layers. Added prop: `onTrigger`. Added method `triggerEvent` to path modules.
- Possibility to simplify paths. Added prop: `simplificationTolerance`.

### Changed

- Both path layer modules. Now they work the same way and `MapLayerPathSlopeGradientModule` extends `MapLayerPathModule`.
- Removed `strokeWidth` prop from `LayerPathSlopeGradient`. Now it uses the same `style` prop like `PathLayer`. Just that the color will be overwritten by the gradient color.

### Fixed

- The zickzacky appearance of `PathLayer`. Now it uses the same way of rendering like the `LayerPathSlopeGradient` component.

## [0.2.0] - 2024-11-06

Markers, hurrah.

### Added

- `LayerMarker` to hold `Marker` components.
    - Markers support raster image or svg symbols. Or symbols fallback to a customizable circle.
    - Markers support `press` and `longPress` events. Furthermore events can be triggered at any position on the map.

### Changed

- Responds types extend the `ResponseBase` interface.

### Fixed

- Example `PickerModalControl`, if options are empty. Conditions have to be boolean, otherwise react wants to render them as text, without `Text` component.

## [0.1.3] - 2024-10-30

Just updated README.md

## [0.1.2] - 2024-10-30

### Fixed

- Layer props: make reactTreeIndex optional. It is required but the MapContainer will mix it in

## [0.1.1] - 2024-10-30

### Fixed

- Publish script changelog

## [0.1.0] - 2024-10-30

### Added

- Better example app.
- Catch blocks to all native module methods. And `onError` function prop to all components and hooks.
- New `MapContainer` prop: `responseInclude`. We don't need to send everything always through the bridge bottleneck.
- New `MapContainer` prop: `mapEventRate`, the update rate of map events.
- `MapContainerModule` method: `setToBounds`.
- Some components respond their `bounds` and more meta data.
- New `LayerPath` prop: `style`. To parse almost all options from js to java `org.oscim.layers.vector.geometries.Style` (`texture` not supported yet).

### Changed

- Migrated all js to typeScript.
- Huge refactor.
- Some variable names and props have changed.

## [0.0.1] - 2024-10-25

First bumpy version

[Unreleased]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.11.0...HEAD
[0.11.0]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.10.0...v0.11.0
[0.10.0]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.9.1...v0.10.0
[0.9.1]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.9.0...v0.9.1
[0.9.0]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.8.3...v0.9.0
[0.8.3]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.8.2...v0.8.3
[0.8.2]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.8.1...v0.8.2
[0.8.1]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.8.0...v0.8.1
[0.8.0]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.7.0...v0.8.0
[0.7.0]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.6.0...v0.7.0
[0.6.0]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.5.3...v0.6.0
[0.5.3]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.5.2...v0.5.3
[0.5.2]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.5.1...v0.5.2
[0.5.1]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.5.0...v0.5.1
[0.5.0]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.4.0...v0.5.0
[0.4.0]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.1.3...v0.2.0
[0.1.3]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.1.2...v0.1.3
[0.1.2]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.1.1...v0.1.2
[0.1.1]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/jhotadhari/react-native-mapsforge-vtm/compare/v0.0.1...v0.1.0
[0.0.1]: https://github.com/jhotadhari/react-native-mapsforge-vtm/releases/tag/v0.0.1
