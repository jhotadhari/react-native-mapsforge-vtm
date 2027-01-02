# AGENTS.md — native side (`android/`)

Layer-mutation and rendering native code for `react-native-mapsforge-vtm`.

## Layout

Under `android/src/main/java/com/jhotadhari/reactnative/mapsforge/vtm/`:

- `modules/` — one hand-written class per layer/map-container (`LayerMarker.java`, `MapContainer.java`,
  etc.), each extending its codegen-generated `NativeXxxSpec` base class.
- `views/` — `MapFragment` (the vtm `MapView` host), `MapsforgeVtmView`, `MapsforgeVtmViewManager`
  (implements the codegen-generated Fabric manager interface), `VtmAnchorView` + `VtmAnchorViewManager`
  (the invisible anchor host component the committed-tree walk reads), `TerrainController` (3D terrain
  and globe of one map: creates and removes vtm's `TerrainLayer`, for a globe without terrain only while
  zoomed out, frees its textures while paused, watches the memory), `TerrainCursorView` +
  `TerrainCursorViewManager` (draws its React children into a picture that the terrain shows at the center
  of the map; shows them itself while there is no terrain).
- `layer/` — custom vtm layer subclasses and shared-layer infrastructure: `PathLayer`, `VectorLayer`,
  `ItemizedLayer`, `GestureLayer` (vtm layer subclasses); `LayerManager` (base class for shared-layer
  managers — owns `ensureSharedLayer()`, entry lifecycle, gesture delegation); `PathLayerJtsWrapper`
  (`LayerPathJts`-specific vtm `PathLayer` wrapper); `ScreenLineRenderer` with `GroundLine` (its line
  along the 3D ground).
- `gnss/` — `GnssManager` (Android `LocationListener` wrapper; see below).
- Top-level shared-layer managers (one per layer type using shared architecture):
  `PathLayerManager extends LayerManager<PathEntry>`, `MarkerLayerManager extends LayerManager<MarkerEntry>`,
  `ShapeLayerManager extends LayerManager<ShapeEntry>`. Each manages entries (drawables/markers) within
  shared `VectorLayer`/`ItemizedLayer` instances, handles hit-testing, ZOMBIE diagnostics, and
  per-entry `scheduleUpdate()` coalescing.
- Top-level helpers: `ElevationReader`/`Utils` (elevation lookups from `.hgt` DEM files), `LayerHelper`/
  `LayerZoomBoundsHelper` (zoom-based layer visibility), `ScreenHit` (hit tests by distance on the
  screen, on a turned or tilted map, on terrain and globe), `RenderThemeMenuLoader` (parses
  `<stylemenu>` from render-theme XML for `useRenderStyleOptions`). `MapFragment` emits map events on
  every vtm frame with no rate limiting.
- `android/strip-vtm-classes.gradle` — reusable Gradle script that strips shadowed vtm classes
  at multiple stages to prevent "Type X is defined multiple times" errors: (1) patches the vtm
  JAR with `zip -d` (crash recovery + automatic post-build restore so the shared Gradle cache
  and node_modules are never left modified). The vendored JARs under `android/libs/vtm-<version>/`
  are detected and patched at CONFIGURATION time (in `projectsEvaluated`, before AGP fingerprints
  the desugar/mergeExtDex file inputs), with the strip task wired as a dependency of
  `desugar*FileDependencies`/`mergeExtDex*`; when no vendored JAR exists (older releases) the
  script falls back to resolving the vtm artifact by coordinates and patching the Gradle cache
  copy plus transform-cache duplicates. (2) at configuration time, excludes shadowed `.java`
  source files from the core library's compilation via Gradle's `SourceDirectorySet.exclude()`
  (non-destructive; a no-op since vtm 0.29.0, when the shadow sources were deleted). (3) at
  execution time, cleans stale `.class`/`.dex` build artifacts and the
  `runtime_library_classes_jar` directory from the core library's build tree before DEX merging.
  Applied via `apply from:` in the consuming app's `android/app/build.gradle`; extensions declare
  `ext.shadowedClasses` in their own `build.gradle`, and with `ext.shadowedClassOrigins` the
  fingerprints of the originals: the build fails when the bundled vtm has others.

## Threading model

`LayerZoomBoundsHelper` binds and unbinds its map listeners on the UI thread, one per layer: vtm fires
map events there, and its `EventDispatcher` is not thread safe.

All mutations to `mapView.map().layers()` (add, remove, reorder) flow through
`MapMutationQueue.flush()` on the **UI thread** (Main Looper), which delegates the actual
`layers()` mutation to `LayerStackController` (`removeAll`, `applyPlan` → `reorderMinimalMoves`,
`removeLayerSync`).

Three **sanctioned exceptions** bypass the queue:

1. **`removeLayerSync()`** — used during teardown (`LayerManager.destroy()`), when the async
   flush may never run. UI-thread only.
2. **`MapFragment`'s internal `GestureLayer`** — added/removed directly (it's a vtm-internal
   layer, not JS-managed).
3. **The terrain layer of `TerrainController`** — added/removed directly on the UI thread. It changes how
   all layers are drawn and has no place in their order. When removed it still goes through
   `releaseLayer()` (`MapMutationQueue.releaseUnmanagedLayer()`).

```
 Native Modules Thread (TurboModule)          UI Thread (Main Looper)
 ================================             =======================

 createLayer (async)  ──enqueue──>  ┌─────────────────────────────┐
 removeLayer (async)  ──enqueue──>  │  MapMutationQueue.flush()    │
 reorderLayers        ──enqueue──>  │  ─────────────────────────  │
                                     │  1. Remove stale layers      │
 animateTo()          ──dispatch──> │  2. Add new layers (append)  │
 getPosition()        ──dispatch──> │  3. Apply absolute plan (LIS)│
                                     │  4. updateMap() once         │
 scheduleUpdate()     ──post─────>  │  updateMap() coalesced       │
 (LayerManager +       (CAS+Handler)│  (per-entry geometry changes)  │
  Marker/Path/Shape)                 └─────────────────────────────┘

 LayerManager.ensureSharedLayer() blocks with future.get()
 until the shared layer is placed on the UI thread — this is
 the ONLY cross-thread blocking wait. Everything else is
 fire-and-forget from the JS side.
```

**Key rules:**
- Apart from these, `MapMutationQueue.flush()` (delegating to `LayerStackController`) is the only runtime
  place that calls `layers().add/remove` and the batch-level `updateMap()`. Adds are **appended** (each new
  entry uses the `APPEND_PRIORITY` placeholder); their final position comes from the absolute plan
  (`LayerStackController.applyPlan`) applied in the same flush. `reorderLayers` uses
  `reorderMinimalMoves` (LIS); when the first element of the target order is not in the LIS it
  inserts before the first existing JS-managed layer (not index 0, which would push layers before
  vtm-internal layers like GestureLayer).
- The listener of `MapFragment.bindUpdateListener()` runs on the **UI thread**, once per frame
  (vtm's `Map.prepareFrame()` fires the map events there), and writes position data to C++ `Synchronizable` primitives via `MapPositionWriter.nativeSetPosition()`
  (thread-safe mutex). See `android/src/main/cpp/MapPositionWriter.cpp`.
- `scheduleUpdate()` (in `LayerManager` + per-type subclasses) coalesces per-entry `updateMap()`
  onto the UI thread via `AtomicBoolean` CAS + `Handler.post`.
- `MapContainer.animateTo()` / `getPosition()` dispatch to the UI thread via `UiThreadUtil.runOnUiThread`.
- `MapFragment.onDestroy()` must tear down all `LayerManager` instances **and** `GnssManager`
  (`gnssManager.stop()`) **before** `mapView.onDestroy()`, or shared layers silently leak and the
  GNSS listener continues firing into a dead map.
  When Android destroys the activity, the fragment's view is already gone in `onDestroy()`: use the
  remembered `ownerView`/`ownerHandle` there, `getMapsforgeVtmView()` returns null.
- `LayerHelper.addLayerAsync` / `removeLayerAsync` are the API — they enqueue into
  `MapMutationQueue`. The old synchronous `addLayer`/`removeLayer` methods were removed (breaking change).

- vtm's `Layers.remove()` does NOT call `onDetach()`. `LayerStackController.releaseLayer()` does, for
  every permanently removed tile/label layer: signal the loader threads (UI thread), await them
  (`LayerRelease` thread), then clear tiles, theme textures, detach, dispose the disk cache (UI thread).
  On map teardown vtm detaches the layers itself, and `LayerStackController.clear()` disposes their disk
  caches. A layer that never got on the map goes through `LayerStackController.discard()`.
  Don't detach in the modules, and never for a remove + re-add (reorder): a detached tile layer is dead.

**Read-only / non-layers-mutating on the native-modules thread:**
- `LayerHelper.getLayer()` / `getLayers()` — reads `MapMutationQueue.getKnownLayers()` (ConcurrentHashMap).
- Marker/Path/Shape entry creation — operates on already-registered shared `Layer` objects
  (adds drawables/markers to `VectorLayer`/`ItemizedLayer`), not on `map.layers()`.

## Shared-layer managers

### Marker batching

`MarkerBatchQueue` (`src/compose/MarkerBatchQueue.ts`) collapses N `createMarker`/`removeMarker`
calls into 1 `createMarkers` + 1 `removeMarkers` batch call, flushed on the microtask boundary
(`Promise.resolve().then()`) with a 16ms safety max-wait `setTimeout`. Call
`drainQueue(nativeNodeHandle)` on map destruction to reject pending operations.

### Path update batching

`PathUpdateBatchQueue` (`src/compose/PathUpdateBatchQueue.ts`) collapses N per-entry
`updateCoordinates` calls into one native `updateLayers` call per frame (same microtask + 16ms
max-wait pattern). Native side: `LayerPath.updateLayers` loops `PathLayerManager.updatePaths`,
which calls `update()` per item (per-item error capture) and coalesces the `scheduleUpdate()`.
A null `update()` (entry gone — a benign update/remove race) is logged, not errored.

### Path drawables

vtm searches, sorts and converts all visible drawables again while the map moves, and starts a new
draw call whenever the `Style` instance changes. So `PathLayerManager`:

- draws a plain line in chunks of `CHUNK_POINTS`, which share their end point. Lines with
  screen-anchored points have one drawable per segment with reversed coordinates
  (`updateAnchoredEntries` relies on the index), patterned lines have a single one.
- fills up the last chunk when a line grows, and does nothing when neither positions nor style changed.
- replaces drawables while holding the layer's monitor, so the worker thread never sees half a line.
- shares `Style` instances (`shareStyle`). `styleKey` must have all fields of `Style`.

On the 3D ground a tile is drawn again when the stamp of a drawable in it changed
(`VectorLayer.getStamp`, by style instance, priority and positions).

### Marker sort direction

Markers inside a shared `ItemizedLayer` fragment are ordered by **ascending** `positionIndex`
(lower z first); equal priorities break by **ascending `creationSeq`** — a monotonic
sequence (`AtomicLong`) assigned in source order at validation time. `applyEntryPriorities`
rebuilds the item list in this order (sort outside the layer lock, then a single O(n) swap).
`positionIndex` is a sparse priority from the JS `PriorityAllocator`, applied via
`applyEntryPriorities` (not a create-time param); new markers append and are re-ordered on the
next `applyEntryPriorities`.

Path/Shape managers use `VectorLayer`, which sorts by `getPriority()` ascending — no tie-break.

### ZOMBIE diagnostics

A deliberate, systematic defensive pattern that prevents "zombie" native resources — GPU objects
(drawables, layers) that outlive their JS-side references (teardown races where the map is
destroyed while async operations are in-flight).

The three managers (`PathLayerManager`, `MarkerLayerManager`, `ShapeLayerManager`) log
`"ZOMBIE: ..."` **warnings** when they detect an operation targeting an already-destroyed shared
layer. These are expected during teardown, not errors. When a zombie is detected, the manager
clears its drawable references so the GC can collect them (the drawables remain in the
`VectorLayer`'s QuadTree and render as zombies until the shared layer itself is destroyed).

The JS side (`useNativeLayerLifecycle`'s `uuidRef`, `SceneSync.destroy()`) prevents zombies from
being created in the first place — see the root `AGENTS.md`.

## ElevationReader

Provides elevation lookups from `.hgt` DEM files, with a two-level cache: an in-memory `dataCache`
(`HgtTileCache`) and a filename index (`fileIndex`, built once at construction).

**Tile storage:** tiles are read-only memory-mapped (`MappedHgtGrid`, `FileChannel.map` +
`MappedByteBuffer.load()` on the preload thread) → ~0 Java heap per tile. `DemFileFS` and
`content://` files (`DemFileAndroidContent`, via `ContentResolver.openFileDescriptor` + the fd's
channel; needs a seekable fd) are mapped; the `File`/`Uri`/resolver are reached by reflection on
mapsforge's protected fields (lookup failure → fallback). Unmappable files fall back to one
exact-size read into a flat `short[]` (`ArrayHgtGrid`). `HgtGrid`/`MappedHgtGrid`/`ArrayHgtGrid`/
`HgtInterpolator`/`HgtTileCache` are pure Java (no Android deps, host-JVM testable).
`HgtTileCache` caps the tile **count** (`CACHE_MAX_TILES`=10, `setCacheCapacity`) and, separately,
the Java heap of array-fallback tiles (12 MB; mapped tiles are charged 1 KB). The preload task
catches `OutOfMemoryError` (treated as a miss; evicts the older half of the cache).

Three executors/threads:

| Thread | Role |
|---|---|
| **UI thread** (map events, once per frame) | `MapFragment.getResponseBase()` calls `getElevation(lng, lat, 100)` (100ms-debounced overload — never blocks on I/O). |
| **`PRELOAD_EXECUTOR`** (single thread, shared by all readers) | Immediate `preload()` (map + pre-fault a `.hgt`), used by the JS `getAltitudeAtPosition` API (delay=0). |
| **`DELAYED_PRELOAD_EXECUTOR`** (single-thread scheduled) | Debounced preloads from the per-frame hot path. |

vtm's tile loader threads read the heights for 3D terrain with `getElevationBlocking()`, from a reader of
their own (`TerrainController.Source`). It loads a missing tile right there, one at a time, so never call
it on the UI, render or native-modules thread.

**Debounced preload (single-slot):** `schedulePreload()` holds at most one pending delayed preload;
a **different** tile cancels the prior, a **same** tile leaves the timer running.

**In-flight dedup:** `inFlightPreloads` prevents duplicate `preload()` tasks per filename.

**`hasDataFor(lng, lat)`:** true if the tile index contains the coordinate — fast, thread-safe, no
I/O. Exposed to JS as `hasDataAtPosition`.

Native additions supporting elevation enrichment: `isTileCached(lng, lat)` (direct `HgtTileCache` lookup,
never preloads) and `setCacheCapacity(int maxTiles)` (`HgtTileCache.resize()`).

## On-disk tile cache (`SizeLimitedTileCache`)

`Utils.buildTileCache` builds the SQLite on-disk tile cache for the two layers that support one
(`LayerHillshading`, `LayerMBTilesBitmap`; the only two `buildTileCache` callers). It uses a local
**`SizeLimitedTileCache`** — a size-enforcing replacement for vtm's `org.oscim.android.cache.TileCache`,
whose `setCacheSize` is a stub (only clears on 0, otherwise unlimited — upstream discussion #1212).

- `setCacheSize(long bytes)` is reused in place: `<= 0` clears (matching vtm's stub), `> 0` sets the
  byte budget; `buildTileCache` passes `cacheSize` (MB) as `cacheSize * 1024 * 1024` bytes.
- **Init runs on a dedicated worker thread** (open + `last_access` index +
  `SUM(size)` seed): the caller thread (native modules queue) must never block on a
  gigabyte-scale cache. Until ready, reads miss and writes are skipped; on failure the cache is disabled
  gracefully (all SQL failures are swallowed and logged — a tile cache must never break the tile
  pipeline).
- **Enforcement is a background trimmer**: a daemon thread waits until the cache is over budget and evicts the
  least-recently-accessed rows, stopping each pass as soon as the total drops under budget.
  Field-learned constraints: eager full pruning at `setCacheSize` OOM'd the native allocator
  (1.6 GB → 100 MB in one go), per-save eviction caused ~600 ms tile-loader contention, and a
  fixed 256-row batch emptied a ~50 MB cache in one pass (only a few hundred rows fit at that
  size) — the "cache clears itself" bug. Small passes (16 candidates) with a stop-at-budget check
  hold the cache just under the limit.
- An index on `last_access` (`idx_tiles_last_access`, created at init) keeps the
  eviction SELECT from full-sorting the table.
- Caches of older versions (v1: vtm's `TileCache`, up to 0.10.0) are deleted, not migrated: they may
  contain damaged hillshading tiles (`deleteIfOutdated`).
- The `size` column holds the length of `data`; `last_access` is maintained on put and on read (true LRU); the running total is
  seeded with `SELECT SUM(size)` at open. `INSERT OR REPLACE` fixes the stock cache's
  PK-conflict throw on re-put.
- The cache dir is `{cacheDirBase}/{cacheDirChild}`; straymap derives `cacheDirChild` per layer
  config and reports the size in its CacheManager/CacheControl.

Delete this class once an upstream vtm release implements the same limit, and point `buildTileCache`
back at vtm's `TileCache` with the upstream API.

## GNSS position streams

`GnssManager` (`android/…/gnss/GnssManager.java`) wraps Android's `LocationManager` to deliver two
GNSS position streams. It is owned by the application-scoped **`GnssModule`** TurboModule
(`android/…/modules/GnssModule.java`), controlled via `setFilter()` (set starts / clear stops) —
not by the map view — and emitted as device events: `onGnssLive` (every fix) and `onGnssPosition`
(recording-qualifying only). The module keeps its own `ElevationReader` slot in the shared
registry (`MapContainer.putElevationReader`), configured via `setHgtDirPath`.

The listener registers with **raw parameters** (0 ms / 0 m), so the live stream never thins to the
recording cadence. `onGnssLive` fires per fix (~1 Hz) guarded only against garbage accuracy (the
weaker of a 100 m cap and `minAccuracyMeters`). `onGnssPosition` fires only when accuracy ≤
`minAccuracyMeters` AND ≥ `minTimeSec` elapsed AND ≥ `minDistanceMeters` moved since the last
qualifying position — replicating the old `requestLocationUpdates(minTime, minDistance)` semantics.

Filter config: `minDistanceMeters` (~5m default), `minTimeSec` (~2s default), `minAccuracyMeters`
(~20m default), `provider` (`'satellite'`/`'network'`), `altitudeSource`
(`'dem-only'`/`'gnss-only'`/`'dem-preferred'`(default)/`'gnss-preferred'`).

Altitude: when not `'gnss-only'`, `GnssManager` calls `ElevationReader.getElevation` for DEM altitude
(fast cache hit; miss → null + background preload, no blocking retry). `MapFragment.updateGnssFilter()`
manages lifecycle; `onDestroy()` stops the listener; `start()` is idempotent and handles
`SecurityException` by emitting an error through both callbacks.
