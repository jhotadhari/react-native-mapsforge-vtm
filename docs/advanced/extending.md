# Extending `react-native-mapsforge-vtm`

This library provides hooks and patterns for building custom layer-type extensions
that integrate with the map's scene-based ordering, lifecycle management, and
native rendering pipeline.

## Quick start

The `ext-plan` OpenCode skill walks through architectural questions
and scaffolds a complete extension repo using `create-react-native-library`. It
handles all boilerplate: bob build setup, example app, Android configuration,
prettier/eslint/release-kit tooling, and the verbose hierarchical Java namespace
(`com.jhotadhari.reactnative.mapsforge.vtm.ext.<name>`).

The skill lives at [`.opencode/skills/ext-plan/SKILL.md`](../../.opencode/skills/ext-plan/SKILL.md).
It is **auto-discovered** by OpenCode — no manual registration needed. OpenCode
scans `.opencode/skills/` for subdirectories containing a `SKILL.md` file (with
YAML frontmatter declaring `name` and `description`). Because the file follows this
convention, you can trigger it by mentioning `ext-plan` in an OpenCode chat prompt
in this repo.

If you're reading this from an extension repo (not the core library), copy the
`ext-plan/` skill directory into your own `.opencode/skills/` to make it
available there too.

## Architecture of an extension

An extension is a separate npm package that depends on `react-native-mapsforge-vtm`
as a peer dependency. It uses the library's public extension hooks to create React
components that render custom content on the map.

### Three patterns (pick one)

| | Pattern A: JS-only | Pattern B: TurboModule | Pattern C: vtm-shadowing |
|---|---|---|---|
| Native code? | No | Yes (TurboModule) | Yes (TurboModule + vtm patches) |
| vtm classes shadowed? | No | No | Yes (LineBucket, RenderBuckets, etc.) |
| Custom GLSL shaders? | No | No | Yes |
| Complexity | Low | Medium | High |
| Example | `useSlopeColoring` hook | Custom tile source (ext-grib, not finished but functional) | Color-ramp paths (ext-path-color-ramp) |
| Best for | Calculations, color mapping, data transforms | New layer types using existing vtm rendering | New GPU rendering effects |

### Extension API (public)

The public extension API lets a third-party component render a custom layer
type and integrate with the scene-based ordering. Import from the main package:

```tsx
import {
  MapHandleContext,
  useLayerAnchor,
  useLayerEntry,
  useSceneUuidBinding,
  useSceneFragmentUuid,
  useSceneFragmentReady,
  useSceneBusy,
  useNativeLayerLifecycle,
  registerEntryPriorityHandler,
  fragmentUuidFor,
  runUuidFor,
  LayerScene,
  SceneSync,
} from 'react-native-mapsforge-vtm';
```

Also exported as types: `MapHandleContextValue`, `UseLayerAnchorOptions`, `CreateFlags`,
`RemoveFlags`, `ErrorBase`, `ErrorWithErrorMsg`, `ResponseBase`, `Position`.

#### `MapHandleContext` — React context

Provides `nativeNodeHandle` (the map view's Android view tag, `null | number`),
`scene` (the `LayerScene` — single source of truth for ordering), and `sync`
(the `SceneSync` presenter).

```tsx
const { nativeNodeHandle, scene, sync } = useContext(MapHandleContext);
```

#### `useLayerAnchor(options)` — anchor registration

Renders an invisible `VtmAnchorView` and registers an `AnchorDescriptor` with
the scene. Every layer-stack component renders one anchor; the committed-tree
walk reads anchor uids in tree order and feeds the scene.

```tsx
const { uid, element } = useLayerAnchor({
  kind: 'layer',      // 'layer' | 'fragment' | 'scope'
  layerType: 'path',  // for shared-layer fragment grouping
  shared: true,       // hosted by a shared fragment manager
});
```

`UseLayerAnchorOptions`:

| Option | Type | Meaning |
|---|---|---|
| `kind` | `'layer' \| 'fragment' \| 'scope'` | Anchor kind. Dedicated layers and type-run members use `'layer'`; `SharedLayer`/`LayerMarker` use `'fragment'`; `ReindexScope` uses `'scope'`. |
| `active` | `boolean` (default `true`) | When false the anchor is neither rendered nor registered. |
| `layerType` | `string` (optional) | A type string like `'path'`, `'marker'`. Used for fragment grouping. |
| `fragmentId` | `string` (optional) | Owner id for `kind: 'fragment'` (SharedLayer instance id / LayerMarker uid). |
| `shared` | `boolean` (optional) | True when the layer type is hosted by a shared fragment manager. |
| `scopeOrder` | `number` (optional) | Explicit ordering priority, `kind: 'scope'` only. |

#### `useLayerEntry(options)` — entry declaration

Declares an entry (drawable/marker) inside a fragment owner. Returns the entry
uid used for `attachUuid`.

```tsx
const entryUid = useLayerEntry({
  active: true,        // false when the component is standalone/anchored
  fragmentId: sharedId,
  layerType: 'path',
  sortIndex: order ?? vtmSortIndex,
  uuid,
});
```

#### `useSceneUuidBinding(anchorOrEntryUid, uuid)` — uuid binding

Binds a resolved native uuid to an anchor/entry uid so the plan can resolve the
fragment's position.

#### `useSceneFragmentUuid(anchorUid)` — standalone type-run fragment key

Returns the scene-authoritative fragment uuid (`run:<first-member>`) for a
standalone shared layer's anchor. A standalone component must create its native
entry under this key (never a self-keyed one) to keep the implicit type-run
collapse alive. Returns `null` until the run key is known.

```tsx
const runFragmentUuid = useSceneFragmentUuid(anchorUid);
// create under: runFragmentUuid ?? scene.plan().runKeysByAnchor.get(anchorUid) ?? runUuidFor(anchorUid)
```

#### `useSceneFragmentReady(fragmentId, layerType)` — grouped-entry readiness

Reactive check that a grouped entry's owning fragment is present in the
committed plan. Gate grouped entry creation on it so the atomic-add order hint
is correct on first mount (avoids a transient wrong-z that would otherwise be
self-healed only by the debounced reorder).

```tsx
const ready = useSceneFragmentReady(sharedId, 'path');
```

#### `useSceneBusy()` — ordering-work signal

Reactive `boolean` that the layer-scene presenter has pending/in-flight ordering
work (walk, sync, entry-priority commits, or unapplied mutations). Re-renders
only on true↔false transitions — wire it to an app-level loading indicator.

```tsx
const busy = useSceneBusy();
```

#### `fragmentUuidFor(fragmentId, layerType)` / `runUuidFor(firstMemberUid)`

Deterministic native-identity builders shared between the scene model and the
React bindings — both sides must produce identical strings. `fragmentUuidFor`
yields `frag:<owner>:<type>`; `runUuidFor` yields `run:<anchor>`.

#### `registerEntryPriorityHandler(layerType, handler)` — priority bridge

Registers the `applyEntryPriorities` bridge for a layer type. `SceneSync` calls
the handler with `{ nativeNodeHandle, fragmentUuid, assignments }` to apply
sparse drawable priorities natively.

#### `LayerScene` / `SceneSync`

The scene model and presenter. Advanced extensions that need to read the
committed plan (`scene.plan()`) or schedule a walk (`sync.scheduleWalk()`) use
these directly.

#### `useNativeLayerLifecycle({ enabled, create, remove, onError?, recreateKey? })` — hook

State machine: `null → false → uuid`. The hook handles mount/create, prop-change
re-creation (`recreateKey`), unmount cleanup, and error reporting.

```tsx
const { uuid, triggerCreate, triggerRemove } = useNativeLayerLifecycle({
  enabled: !!mapFile,
  recreateKey: JSON.stringify([mapFile]),
  create: async (flags) => {
    const { uuid } = await MyModule.createLayer({ nativeNodeHandle, mapFile });
    return uuid;
  },
  remove: async (uuid, flags) => {
    return MyModule.removeLayer({ nativeNodeHandle, uuid });
  },
  onError: (err) => console.error(err),
});
```

| Parameter | Type | Meaning |
|---|---|---|
| `enabled` | `boolean` | Gates whether `create` is attempted. While `false`, `uuid` stays `null`. Flipping back to `true` re-attempts creation. |
| `create` | `(flags: CreateFlags) => Promise<TUuid>` | Calls the native create method and returns the new UUID string. |
| `remove` | `(uuid: TUuid, flags: RemoveFlags) => Promise<boolean>` | Calls the native remove method. Return `true` on success. |
| `onError` | `null \| ((err: ErrorBase) => void)` (optional) | Error handler, called with the errors of `create` and `remove`. The latest one is called; it may be written inline. |
| `recreateKey` | `string` (optional) | Everything that is baked into the native resource, as one string. When it changes, the resource is removed and created again, also when the last create failed or is still running; the last value wins. |

`CreateFlags`:

| Flag | Default | Meaning |
|---|---|---|
| `triggerOnCreate` | `true` | Fire the `onCreate` callback on the native side. |
| `triggerOnChange` | `false` | Fire the `onChange` callback on the native side. |
| `isCurrent()` | | Passed to `create` by the hook. `false` when a newer create has replaced this one: fire no callbacks, the hook removes the resource without `onRemove`. Ask when the native call resolves. |

`RemoveFlags`:

| Flag | Default | Meaning |
|---|---|---|
| `triggerOnRemove` | `true` | Fire the `onRemove` callback on the native side. |
| `isUnmounted()` | | Passed to `remove` when `recreateKey` replaces a resource (`triggerOnRemove: false`). `true` when the component has unmounted meanwhile: fire `onRemove` then. |

**Return value:**

| Field | Type | Meaning |
|---|---|---|
| `uuid` | `null \| false \| TUuid` | `null` = not yet created/disabled; `false` = create-in-progress; `TUuid` (string) = native resource exists. |
| `triggerCreate` | `(flags?: CreateFlags) => void` | Manually trigger creation (defaults: `triggerOnCreate: true, triggerOnChange: false`). No-op when `enabled` is `false`. Stable identity. |
| `triggerRemove` | `(flags?: RemoveFlags) => Promise<boolean>` | Manually trigger removal (defaults: `triggerOnRemove: true`). Returns `Promise<boolean>` — `false` if no UUID exists. Stable identity. |

**Auto-lifecycle:** The hook auto-creates on mount (when `enabled` is `true`) and
auto-removes on unmount. Replacing the resource with `recreateKey` fires
`onChange` (`triggerOnChange`), or `onCreate` when no create has succeeded yet.
If the new
create then fails, the old resource is already gone, without `onRemove`.
Don't use your own effect with `triggerRemove().then(triggerCreate)` for it: that
does nothing while a create runs or after it failed. The `create` that is running
keeps the callbacks it was started with. If the component unmounts while `create` is still in-flight,
the newly-created resource is immediately removed to balance the lifecycle.

### Core library extensibility hooks (Java)

For extensions that need to customize layer rendering (Pattern B and C), the core
library exposes these hooks on the Java side:

| Hook | Location | Purpose |
|---|---|---|
| `createPathLayerManager(nativeNodeHandle, mapView)` | `LayerPath.java` | Factory method — override to return a custom `PathLayerManager` subclass |
| `drawSegments(...)` | `PathLayerManager.java` | `protected` — override to customize how a line is split into `LineDrawable` objects and how they are styled. One drawable per 100 points, or per segment for lines with screen-anchored points: don't rely on one per segment |
| `getStyleBuilder(styleMap)` | `PathLayerManager.java` | `protected` — override to customize `Style.Builder` creation |

Extension TurboModules override `createPathLayerManager()` to inject their custom
manager without duplicating the full `createLayer`/`removeLayer`/`updateCoordinates`
machinery:

```java
// In your extension's TurboModule (extends LayerPath):
@Override
protected PathLayerManager createPathLayerManager(int nativeNodeHandle, MapView mapView) {
    return ColorRampPathLayerManager.get(nativeNodeHandle, mapView);
}
```

## Pattern A: JS-only extension

No native code. Hooks, utilities, calculations on the JS side. Components use
existing `<LayerPath>`, `<LayerMarker>`, etc. from the core library.

### File structure

```
ext-<name>/
├── package.json
├── tsconfig.json
├── src/
│   ├── index.tsx
│   ├── hooks/
│   └── utils/
└── (no android/ dir)
```

### Example: a slope-coloring hook

```tsx
// ext-slope-utils/src/hooks/useSlopeColoring.ts
export function useSlopeColoring(coordinates, demData) {
  return useMemo(() => {
    const slopes = calculateSlope(coordinates);
    const colors = slopes.map(s => slopeToColor(s));
    return colors;
  }, [coordinates, demData]);
}

// Consumer:
const colors = useSlopeColoring(trailCoords, demTiles);
// Pass colors to existing <LayerPath> instances split by color group
```

Core library hooks needed: typically none.

## Pattern B: TurboModule (new layer using existing vtm rendering)

Creates a new TurboModule that extends an existing `LayerManager` from the core
library. No vtm class shadowing — reuses vtm's existing `VectorLayer`,
`ItemizedLayer`, or `TileSource` infrastructure.

### File structure

```
ext-<name>/
├── package.json
├── tsconfig.json
├── src/
│   ├── index.tsx
│   ├── components/LayerXxx.tsx
│   ├── NativeModules/NativeLayerXxx.ts
│   └── hooks/
├── android/
│   ├── build.gradle
│   └── src/main/java/.../
│       ├── XxxPackage.java          ← ReactPackage for autolinking
│       └── modules/LayerXxx.java    ← TurboModule implementation
└── (no vtm shadow classes)
```

### Two rendering strategies

#### Strategy B1: Custom TileSource (simpler, faster to ship)

Implement `org.oscim.tiling.ITileDataSource` and extend `org.oscim.tiling.TileSource`
directly. Feed into vtm's existing `BitmapTileLayer`. Best for data that can be
rasterized per tile (weather grids, heatmaps, radar data).

```java
public class MyTileSource extends TileSource {
    @Override
    public ITileDataSource getDataSource() {
        return new MyTileDataSource(this);
    }
}

public class MyTileDataSource implements ITileDataSource {
    @Override
    public void query(MapTile tile, ITileDataSink sink) {
        // 1. Convert tile.tileX/tileY/zoomLevel → lat/lon bounds
        // 2. Sample your data grid
        // 3. Render to android.graphics.Bitmap
        // 4. sink.setTileImage(bitmap)
        // 5. sink.completed(QueryResult.SUCCESS)
    }
}
```

Reference: `LayerHillshading.java` in this repo.

#### Strategy B2: Custom vtm Layer (more control, more complex)

Extend `org.oscim.layers.Layer` directly. Get the Mercator projection matrix from
vtm's rendering pipeline. Render to OpenGL in `update()`/`render()`. Best for
animated content (particles, real-time data) or when you need shader-level effects.

```java
public class MyLayer extends Layer {
    public MyLayer(Map map) {
        super(map);
    }

    @Override
    public void update() {
        // Called before each render frame
    }

    @Override
    public void render(GLViewport viewport) {
        // Direct OpenGL rendering
    }
}
```

Core library hooks needed: factory method in existing TurboModule if extending a
`LayerManager`. The core library currently exposes `createPathLayerManager()` in
`LayerPath` and `drawSegments()` / `getStyleBuilder()` in `PathLayerManager` (all
`protected`) for this purpose.

## Pattern C: vtm class shadowing (new GPU rendering)

When the extension needs new vertex attributes, custom GLSL shaders, or changes to
vtm's internal rendering pipeline. The extension places modified copies of vtm JAR
classes in its own source tree — the Android Gradle classpath gives these compiled
classes precedence over the originals in the vtm JAR.

vtm is LGPL-licensed, which explicitly allows this pattern. Only shadow the minimum
set of classes needed (typically 2–3). Add an LGPL attribution comment at the top
of each shadowed file.

### When to use Pattern C

- Per-segment or per-vertex data passed to the GPU (new vertex attributes)
- Custom GLSL shaders for fragment-level effects (color ramps, gradients, animation)
- Changes to vtm's render pipeline (bucket compilation, draw call setup, texture binding)
- The feature cannot be achieved by extending existing vtm Layer classes

### File structure

```
ext-<name>/
├── (all Pattern B files)
├── android/src/main/
│   ├── assets/
│   │   └── shaders/
│   │       └── custom_shader.glsl      ← shadows vtm JAR shader
│   └── java/
│       ├── org/oscim/renderer/bucket/
│       │   ├── LineBucket.java         ← shadows vtm JAR class (LGPL attribution)
│       │   └── RenderBuckets.java      ← shadows vtm JAR class (VERTEX_CNT change)
│       └── com/jhotadhari/reactnative/mapsforge/vtm/ext/<name>/
│           ├── CustomVectorLayer.java
│           ├── CustomLayerManager.java
│           └── modules/LayerXxx.java
```

### What changes in each shadowed class

| Shadowed class | Typical change |
|---|---|
| `RenderBuckets.java` | `VERTEX_CNT[LINE]` (or other bucket type): increase stride for new vertex attrib |
| `LineBucket.java` | New vertex attribute (`a_value`), new `addVertex` overload, modified `Shader` and `Renderer` inner classes |
| `PolygonBucket.java` | Same pattern for polygon rendering |
| `TextureBucket.java` | Additional texture bindings or sampler uniforms |

### GLSL shaders

Place modified shaders in `android/src/main/assets/shaders/`. Android asset merging
gives these precedence over the same-named files in the vtm JAR. Use new shader
filenames (e.g., `line_aa_value.glsl` instead of overwriting `line_aa.glsl`) to
avoid conflicts with other extensions.

For OpenGL ES 2.0 compatibility:
- Use `sampler2D` (not `sampler1D` — unsupported in GLES 2.0)
- For 1D color ramp lookups: `texture2D(u_ramp, vec2(v_value, 0.5))` with a 256×1 RGBA8 texture

### Example: color-ramp paths

See [`react-native-mapsforge-vtm-ext-path-color-ramp`](https://github.com/jhotadhari/react-native-mapsforge-vtm-ext-path-color-ramp)
for a working extension that shadows `LineBucket` and `RenderBuckets` to add a
per-vertex `a_value` attribute and a `u_colorRamp` sampler2D uniform. The vertex
format changes from 4 shorts (x, y, dx, dy) to 5 shorts (x, y, dx, dy, value).

Core library hooks needed: `drawSegments()` (`protected`) and `createPathLayerManager()`
factory method — see the Java extensibility hooks table above.

### Resolving DEX class conflicts

Shadowed vtm classes cause a DEX merge failure at the app level because both the
extension's modified `.class` files and the original vtm JAR's versions have the
same fully-qualified name. The library provides a reusable Gradle script that
patches the vtm JAR (removing the original `.class` entries) and cleans stale
build artifacts from the core library before DEX merging.

**In the extension's `android/build.gradle`**, declare which classes you shadow:

```groovy
ext.shadowedClasses = [
    'org.oscim.renderer.bucket.LineBucket',
    'org.oscim.renderer.bucket.RenderBuckets',
]
// The originals they were copied from
ext.shadowedClassOrigins = [
    'org.oscim.renderer.bucket.LineBucket': '646a4431d5858852d3899d654e51392a6e6cbc2276f1d84cc2f2fb82ea3da9bb',
    'org.oscim.renderer.bucket.RenderBuckets': '581bbb69672c76c82edd65a73dfd0e064fb6714fc43ba596fb121eda6c4f40c5',
]
```

When the bundled vtm has another version of such a class, the build fails and
names it, with the new value. Compare the class with your copy before you change
the value. A shadowed class that is missing in `shadowedClassOrigins` stops the build
too: with an outdated copy, all labels and markers can disappear.

**In the app's `android/app/build.gradle`**, apply the stripping script once:

```groovy
apply from: "${projectDir}/../../node_modules/react-native-mapsforge-vtm/android/strip-vtm-classes.gradle"
```

The script collects `ext.shadowedClasses` from every extension in the dependency
graph (via Gradle's `allprojects` and a `node_modules/` fallback scan for
setups where the extension project doesn't appear in `allprojects`).
It uses a three-pronged approach, all scoped to the current build:

1. **JAR patching** — the `stripShadowedVtmClasses` task removes the
   matching `.class` entries (including inner classes and multi-release JAR
   copies under `META-INF/versions/`) from the vtm JAR with `zip -d`.
   Since version 0.11.0 the JAR is **vendored** inside the core library
   (`node_modules/react-native-mapsforge-vtm/android/libs/vtm-<version>/` —
   vtm has no published artifacts since 0.31.0). The vendored JAR is patched at
   **configuration time** (inside `projectsEvaluated`, before AGP
   fingerprints the file inputs of `desugar<variant>FileDependencies` and
   `mergeExtDex<variant>`), with a `.orig` backup that `buildFinished`
   restores after every build — so node_modules is never left modified.
   The strip task is also wired as a dependency of
   `desugar*FileDependencies`/`mergeExtDex*` so the patch always lands
   first. When no vendored JAR is present (older releases), the script
   falls back to resolving the vtm artifact by coordinates and patching
   the Gradle cache copy plus any transform-cache duplicates. See
   `android/libs/vtm-terrain-1da5fd19/README.md` for how the vendored jars are built.

2. **Configuration-time source exclusion** — the script excludes shadowed
   `.java` source files from the core library's compilation using Gradle's
   `SourceDirectorySet.exclude()`. This is non-destructive: no files are
   deleted from disk and the exclusion is scoped to the current build.
   (It existed for the vtm 0.28.0 era when the core library shipped shadow
   copies of `LineBucket.java`/`RenderBuckets.java`; since 0.29.0 those
   classes come from the vtm JAR itself, so this step is a no-op today and
   the JAR patch does the work.)

3. **Execution-time artifact cleaning** — a `stripShadowedClassesFromProjects`
   task cleans stale `.class` files, `.dex` files, and the
   `runtime_library_classes_jar` directory from the core library's build tree
   before DEX merging, so incremental-build artifacts can't resurrect
   shadowed classes. The task hooks into `mergeLibDex*`/`mergeDex*` for
   reliable timing.

**Multiple extensions:** Two extensions can shadow different classes without
conflict. If two shadow the same class, pass a `prefer` map to resolve:

```groovy
apply from: "...", to: [
    prefer: ['org.oscim.renderer.bucket.LineBucket': 'ext-b-6shorts'],
]
```

The winning extension's class survives; the other extension's class is stripped
from its own output. Without a `prefer` entry, the build fails with a clear
message listing the conflict.

**App with no extensions:** The `apply from:` line is optional — the script is a
no-op when no `ext.shadowedClasses` are found.

**Compiling against vtm:** use the JARs of the core library, so that the
extension is compiled against the vtm it runs with:

```groovy
compileOnly fileTree(
    dir: new File(project(':react-native-mapsforge-vtm').projectDir, 'libs'),
    include: '**/*.jar', exclude: '**/*-natives-*.jar')
```

Always `compileOnly`: with `implementation` or `runtimeOnly` the app gets vtm
twice and fails with duplicate classes. Published artifacts exist only up to
0.31.0 and lack what the bundled version adds.

## TurboModule spec pattern

Every extension that creates native layers needs a TurboModule spec. Follow this
structure (in `src/NativeModules/NativeLayerXxx.ts`):

```typescript
import type { TurboModule } from 'react-native';
import { TurboModuleRegistry } from 'react-native';
import type { Double, Int32 } from 'react-native/Libraries/Types/CodegenTypes';

interface CreateLayerParams {
  nativeNodeHandle?: Int32;
  // ...extension-specific params
}

interface RemoveLayerParams {
  nativeNodeHandle: Int32;
  uuid: string;
}

export interface Spec extends TurboModule {
  createLayer(params: CreateLayerParams): Promise<Object>;
  removeLayer(params: RemoveLayerParams): Promise<string>;
}

export default TurboModuleRegistry.getEnforcing<Spec>('LayerXxx');
```

**Important:** Types used in `Spec` must be declared inline — react-native-codegen's
TypeScript parser cannot follow cross-file imports. If you need to mirror types
from the core library (e.g., `PathPaint`), copy them inline and add a comment
referencing the canonical source to keep them in sync.

The `package.json` must include:

```json
{
  "codegenConfig": {
    "name": "RNMyExtensionSpec",
    "type": "all",
    "jsSrcsDir": "src",
    "outputDir": {
      "android": "android/generated"
    },
    "android": {
      "javaPackageName": "com.jhotadhari.reactnative.mapsforge.vtm.ext.<name>"
    },
    "includesGeneratedCode": true
  }
}
```

## Java patterns

### ReactPackage for autolinking

Every extension needs a `ReactPackage` for autolinking:

```java
public class MyExtensionPackage extends BaseReactPackage {
    @Override
    public NativeModule getModule(String name, ReactApplicationContext ctx) {
        if (MyLayer.NAME.equals(name)) return new MyLayer(ctx);
        return null;
    }

    @Override
    public ReactModuleInfoProvider getReactModuleInfoProvider() {
        return () -> Map.of(MyLayer.NAME, new ReactModuleInfo(
            MyLayer.NAME, MyLayer.NAME,
            false, false, false, true  // isTurboModule
        ));
    }
}
```

### Threading rules

- Your TurboModule's `createLayer`/`removeLayer` run on the **native modules thread**.
- Use the parent library's `LayerHelper.addLayerAsync()` to enqueue layer mutations —
  it serializes them through `MapMutationQueue.flush()` on the **UI thread**.
- Your `ITileDataSource.query()` runs on vtm's **tile worker thread** (background).
  Bitmap rendering is thread-safe if it only reads immutable data.
- Never call `mapView.map().layers().add/remove` or `mapView.map().updateMap()`
  directly — always go through `LayerHelper` / `MapMutationQueue`.

### Layer render ordering

Layer z-order follows React component tree order. Later siblings render on top.
An extension component participates by rendering an anchor (`useLayerAnchor`)
and, for shared-layer entries, declaring into the scene (`useLayerEntry` /
`useSceneUuidBinding`). The scene plan then drives the absolute native reorder — ordering is not a
create-time parameter:

```typescript
const { element } = useLayerAnchor({ kind: 'layer', layerType: 'mytype', shared: true });
// ...render {element}, and declare the entry when grouped:
const entryUid = useLayerEntry({ active: isGrouped, fragmentId, layerType: 'mytype', uuid });
useSceneUuidBinding(isGrouped ? null : anchorUid, uuid);
```

Entry order within a fragment comes from the owner-injected `vtmSortIndex` (or
`order`), applied natively via `applyEntryPriorities`.

## Reanimated overlays (no native code)

For simple markers that don't need native rendering, use `useMapOverlay` from the
`/reanimated` subpath export. Positions an `<Animated.View>` over a fixed geographic
coordinate at 60fps with zero bridge crossings:

```tsx
import { useMapPosition, useMapOverlay } from 'react-native-mapsforge-vtm/reanimated';
import { MapHandleContext } from 'react-native-mapsforge-vtm';
import Animated from 'react-native-reanimated';
import { useContext, useEffect } from 'react';

// Inside a component under <MapContainer>:
const { nativeNodeHandle } = useContext(MapHandleContext);
const pos = useMapPosition();
const overlay = useMapOverlay({ lat: 51.5, lng: -0.12 }, pos);

// Activate the native shared-value bridge for true zero-bridge 60fps.
// Without this, position data still flows but goes through the JS bridge
// (~25fps) instead of directly from the UI thread.
useEffect(() => {
  if (nativeNodeHandle) pos.activateNativeBridge(nativeNodeHandle);
}, [nativeNodeHandle]);

<Animated.View style={[styles.marker, overlay.animatedStyle]} />
```

**`toScreenPosition` and `fromScreenPosition`:** Two Mercator-projection utilities
are also exported from `/reanimated` for converting between geographic coordinates
and screen-space pixel positions. These run as worklets (UI-thread) and can be used
inside `useDerivedValue` / `useAnimatedStyle`:

```tsx
import { toScreenPosition, fromScreenPosition } from 'react-native-mapsforge-vtm/reanimated';
import { useMapPosition } from 'react-native-mapsforge-vtm/reanimated';

const pos = useMapPosition();
// Convert a geo coordinate to screen pixel position (worklet):
const screenPoint = toScreenPosition({ lat: 51.5, lng: -0.12 }, pos);
// screenPoint: { x: number, y: number } — pixel position on the map view
```

**Limitation (v1):** Bearing and tilt are not accounted for. Correct only when
north-up and untilted. Heights of 3D terrain and the globe aren't either.

## Complete examples

| Extension | Pattern | What it demonstrates |
|---|---|---|
| [`ext-path-color-ramp`](https://github.com/jhotadhari/react-native-mapsforge-vtm-ext-path-color-ramp) | C (vtm-shadowing) | `LineBucket` shadowing + custom GLSL shaders + per-vertex attributes |

---

## OpenCode skill: ext-plan

The `ext-plan` skill (at `.opencode/skills/ext-plan/SKILL.md`) walks through
architectural decisions and scaffolds a new extension repo using
`create-react-native-library`. The scaffolding is somewhat experimental.

The scaffolded output already has bob builder, prettier, eslint, lefthook,
release-kit, example app, and stub TurboModule files — no manual copying needed.

This is an **OpenCode skill**, not a CLI command. To use it, mention `ext-plan`
in an OpenCode chat prompt — for example: "build an extension for heatmap
overlays using ext-plan" or "use the ext-plan skill to scaffold a new layer
type."

The [`ext-path-color-ramp`](https://github.com/jhotadhari/react-native-mapsforge-vtm-ext-path-color-ramp)
extension is the tested reference implementation.
