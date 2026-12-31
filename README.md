# react-native-mapsforge-vtm

React Native components for offline vector maps, built on [mapsforge/vtm](https://github.com/mapsforge/vtm).
Renders OpenStreetMap data from `.map` files, online raster tiles, MBTiles, hillshading from DEM data,
and geometric overlays — all without a network connection (except tile/bitmap layers).

**Android only** · **React Native New Architecture (Fabric + TurboModules)** · **RN ≥ 0.80.0**

## Roadmap

**[ROADMAP.md](./ROADMAP.md)** — Upcoming work prioritizes better markers.

## Requirements

- **React Native ≥ 0.80.0** with the **New Architecture** enabled. The library ships
  pre-generated native code that requires `target_compile_reactnative_options` (introduced in
  React Native 0.80.0).
- **Android only** — `ios/generated` codegen stubs exist so the New Architecture build
  doesn't fail, but there is no real iOS implementation.
- `newArchEnabled=true` in your app's `gradle.properties`.

## Quick Example

```tsx
import {
  MapContainer,
  LayerBitmapTile,
  LayerScalebar,
} from 'react-native-mapsforge-vtm';

const App = () => (
  <MapContainer
    center={[-77.6, -9.1]}
    zoomLevel={12}
    width={400}
    height={600}
  >
    <LayerBitmapTile
      url="https://tile.openstreetmap.org/{Z}/{X}/{Y}.png"
      zoomMax={18}
    />
    <LayerScalebar />
  </MapContainer>
);
```

**[Full documentation →](./docs/README.md)** — API reference covering components, hooks,
utilities, debug tools, and advanced topics.

## Installation

```sh
yarn add react-native-mapsforge-vtm
```

See the **[Installation Guide](./docs/getting-started/installation.md)** for prerequisites,
Android setup, and build configuration.

## Examples

The example app includes **runnable examples** across several categories:

| Category | Examples |
|---|---|
| **layers** | basic, mapsforge, mbtiles-bitmap, hillshading, canvas-adapter, layer-shapes, coastlines, path-jts, markers |
| **mapControls** | pan-zoom, fit-bounds, fly-ease, viewport-orientation, terrain, trigger, multi-map, reanimated-overlay |
| **gestures** | tap-events, layer-order-verification, many-layers, many-shapes, mixed-grouping, shared-layer-grouping, elevation-enrichment |
| **api** | mercator-math, viewport-bbox, map-handle-registry, gnss-track-recording |

To run the example app:

```sh
yarn install
yarn example start      # start Metro (keep running in a separate terminal)
yarn example android    # build & run on device/emulator
```

## Where to get maps

- Vector maps (mapsforge V5 `.map`): [openandromaps.org](https://www.openandromaps.org/en/downloads)
- Raster overview maps (MBTiles): [openandromaps.org — general maps](https://www.openandromaps.org/en/downloads/general-maps)
- Digital elevation models (`.hgt` at 3 arc-second): [viewfinderpanoramas.org](https://viewfinderpanoramas.org/dem3.html)

## Components

| Component | Description |
|---|---|
| [`MapContainer`](./docs/components/map-container.md) | Root map view (Fabric component) |
| [`LayerMapsforge`](./docs/components/layer-mapsforge.md) | Offline vector maps from `.map` files |
| [`LayerBitmapTile`](./docs/components/layer-bitmap-tile.md) | Online raster tiles (OSM, custom) |
| [`LayerMBTilesBitmap`](./docs/components/layer-mbtiles-bitmap.md) | Offline raster from MBTiles |
| [`LayerHillshading`](./docs/components/layer-hillshading.md) | Shaded relief from DEM (`.hgt`) data |
| [`LayerPath`](./docs/components/layer-path.md) | Shared-layer paths for bulk rendering (50–1000+) |
| [`LayerPathJts`](./docs/components/layer-path-jts.md) | Dedicated paths with JTS features and guaranteed z-order |
| [`LayerShape`](./docs/components/layer-shape.md) | Geometric shapes (polygons, circles, rectangles, etc.) |
| [`LayerScalebar`](./docs/components/layer-scalebar.md) | Map scale bar |
| [`LayerMarker` / `Marker`](./docs/components/layer-marker.md) | Marker container + individual markers |
| [`SharedLayer`](./docs/components/shared-layer.md) | Collapse same-type children into shared native layer fragments |
| [`ReindexScope`](./docs/components/reindex-scope.md) | Signal layer reorder to the native stack |

## Hooks

| Hook | Description |
|---|---|
| [`useMap()`](./docs/hooks/use-map.md) | Imperative map control (pan, zoom, animate, fly, fitBounds, altitude/elevation queries) |
| [`useMapEventInterval()`](./docs/hooks/use-map-event-interval.md) | Poll map events at a fixed interval |
| [`useViewportBbox()`](./docs/hooks/use-viewport-bbox.md) | Tile-snapped viewport bounding box with dedup |
| [`useRenderStyleOptions()`](./docs/hooks/use-render-style-options.md) | Read render-theme style menu options |

## Reanimated

Import from `react-native-mapsforge-vtm/reanimated` for worklet-based map utilities. Requires
`react-native-reanimated >= 3.0.0` (optional peer dependency).

| Export | Description |
|---|---|
| [`useMapPosition()`](./docs/advanced/performance.md#map-position-consumption-patterns) | Reanimated shared values for map center, zoom, bearing, tilt — zero bridge crossings with native bridge activated |
| [`useMapOverlay()`](./docs/advanced/performance.md) | Worklet-based overlay positioning (lat/lng → screen coordinates) |
| `toScreenPosition()` / `fromScreenPosition()` | Mercator ↔ screen coordinate conversion callable from worklets |

See **[Performance](./docs/advanced/performance.md#map-position-consumption-patterns)** for the
four-tier consumption pattern guide and native bridge activation setup.

## Utilities

| Export | Description |
|---|---|
| [`enrichCoordinatesWithElevation()`](./docs/api/enrich-coordinates.md) | Batch-enrich coordinate arrays with SRTM elevation data |
| [`createMapHandle()` / `createMapHandleRegistry()`](./docs/api/create-map-handle.md) | Non-React imperative map control factories (for Redux thunks, services, etc.) |
| [Mercator math](./docs/api/mercator-math.md) | Non-worklet projection, tile, and screen-coordinate utilities |
| [GNSS filter](./docs/api/gnss.md) | Native GNSS track-recording with DEM altitude resolution |
| [`CanvasAdapterModule`](./docs/api/canvas-adapter-module.md) | Global text/line/symbol scale configuration |

## Debug tools

| Tool | Description |
|---|---|
| [`useLayerDebugInfo()`](./docs/debug/use-layer-debug-info.md) | Live layer-tree introspection hook |
| [`LayerDebugTree`](./docs/debug/layer-debug-tree.md) | Visual debug overlay component |

## Resources

- **[Documentation](./docs/README.md)** — Full API reference, guides, and advanced topics
- **[Extending the library](./docs/advanced/extending.md)** — Build custom layer-type extensions (JS-only, TurboModule, or vtm-shadowing). Use the "ext-plan" OpenCode skill to scaffold new extensions.
- **[Performance](./docs/advanced/performance.md)** — Scaling guidance, map position consumption patterns, and reanimated native bridge setup
- **[Naming conventions and terminology](./docs/NAMING_TERMINOLOGY.md)** — Inclusive language conventions used in this project
- **[Known Issues](./docs/advanced/known-issues.md)** — Current bugs, limitations, and workarounds

## Contributing

Contributions welcome. Report [issues or suggest features](https://github.com/jhotadhari/react-native-mapsforge-vtm/issues),
or [fork the repository and make pull requests](./CONTRIBUTING.md).

[![liberapay](https://liberapay.com/assets/widgets/donate.svg)](https://liberapay.com/jhotadhari/donate)
[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/H2H3162PAG)

## License

MIT. The bundled vtm is under the LGPL v3 and modified, see
[its README](./android/libs/vtm-terrain-ee058d07/README.md) for the source and the license.

## Apps using react-native-mapsforge-vtm

This library was built as part of **[straymap](https://github.com/jhotadhari/straymap)**
and later extracted as a standalone, reusable package so anyone can pick it up
and use it in their own projects.

Another running app is the [example app](https://github.com/jhotadhari/react-native-mapsforge-vtm/tree/main/example), included in this repository.

## Working extensions

- [`react-native-mapsforge-vtm-ext-path-color-ramp`](https://github.com/jhotadhari/react-native-mapsforge-vtm-ext-path-color-ramp) — Color-ramp path rendering via vtm-shadowing

## Credits

This library is a React Native wrapper around [mapsforge/vtm](https://github.com/mapsforge/vtm).
**All credit for the map rendering engine goes to the mapsforge and vtm projects.**

### Runtime dependencies

**JavaScript** (bundled with the library):
- [lodash-es](https://lodash.com) — tree-shakeable utility functions

**Native (Android)** — bundled via Gradle:
- [vtm](https://github.com/mapsforge/vtm) (after 0.31.0, from
  [our fork](https://github.com/jhotadhari/vtm) with 3D terrain and globe) — the rendering engine, plus
  `vtm-android`, `vtm-themes`, `vtm-jts`, `vtm-http`, `vtm-mvt`, `vtm-android-mvt`,
  and `vtm-hillshading`
- [mapsforge](https://github.com/mapsforge/mapsforge) (0.30.0) — map file reader (`mapsforge-core`,
  `mapsforge-map`, `mapsforge-map-android`)
- [JTS Topology Suite](https://github.com/locationtech/jts) (`jts-core:1.20.0`) —
  geometry engine for path and shape layers
- [AndroidSVG](https://bigbadaboom.github.io/androidsvg/) — SVG rendering for vtm
- [OkHttp](https://square.github.io/okhttp/) / [Okio](https://github.com/square/okio) —
  HTTP client for online tile layers
- [Protocol Buffers](https://github.com/protocolbuffers/protobuf) (protobuf-java 3.x) —
  MVT/vector tile decoding
- [Mapbox Vector Tile — Java](https://github.com/wdtinc/mapbox-vector-tile-java) —
  MVT tile parsing

### Dev dependencies

- [react-native-builder-bob](https://github.com/callstack/react-native-builder-bob) —
  build tooling (codegen, module bundling, type generation)
- [keep-a-changelog](https://www.npmjs.com/package/keep-a-changelog) — CHANGELOG.md maintenance
