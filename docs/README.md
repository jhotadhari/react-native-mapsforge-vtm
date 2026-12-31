# react-native-mapsforge-vtm Documentation

Android offline vector map rendering for React Native, built on [mapsforge/vtm](https://github.com/mapsforge/vtm).

## Getting Started

- **[Installation](./getting-started/installation.md)** — Prerequisites, Android setup, New Architecture
- **[Quick Start](./getting-started/quick-start.md)** — Your first map in 5 minutes

## Components

- **[MapContainer](./components/map-container.md)** — The root map view (Fabric component)
- **[LayerMapsforge](./components/layer-mapsforge.md)** — Offline vector maps from `.map` files
- **[LayerBitmapTile](./components/layer-bitmap-tile.md)** — Online raster tiles (OSM, custom)
- **[LayerMBTilesBitmap](./components/layer-mbtiles-bitmap.md)** — Offline raster from MBTiles
- **[LayerHillshading](./components/layer-hillshading.md)** — Shaded relief from DEM (`.hgt`) data
- **[LayerPath](./components/layer-path.md)** — Shared-layer paths (bulk rendering, 50–1000+ paths)
- **[LayerPathJts](./components/layer-path-jts.md)** — Dedicated paths (JTS features, guaranteed z-order, 1–30 paths)
- **[LayerShape](./components/layer-shape.md)** — Geometric shapes (polygons, circles, rectangles, hexagons, points)
- **[LayerScreenLine](./components/layer-screen-line.md)** — Lines between points of the screen and of the map
- **[TerrainCursor](./components/terrain-cursor.md)** — React content that lies on the 3D terrain at the center of the map
- **[LayerScalebar](./components/layer-scalebar.md)** — Map scale bar
- **[LayerMarker](./components/layer-marker.md)** — Marker container with group-level defaults
- **[Marker](./components/marker.md)** — Individual map marker
- **[SharedLayer](./components/shared-layer.md)** — Collapse children into shared native layer fragments
- **[ReindexScope](./components/reindex-scope.md)** — Signal layer reorder to the native stack

## Hooks

- **[useMap](./hooks/use-map.md)** — Imperative map control (pan, zoom, animate, fly, fitBounds)
- **[useMapEventInterval](./hooks/use-map-event-interval.md)** — Poll map events at a fixed interval
- **[useViewportBbox](./hooks/use-viewport-bbox.md)** — Tile-snapped viewport bounding box with dedup
- **[useRenderStyleOptions](./hooks/use-render-style-options.md)** — Read render-theme style menu

## Advanced

- **[Layer Ordering](./advanced/layer-ordering.md)** — How z-order works, SharedLayer, `ReindexScope`
- **[Performance](./advanced/performance.md)** — Batch insertion, shared layers, avoiding recreations
- **[Extending](./advanced/extending.md)** — Build custom layer-type extensions (JS-only, TurboModule, vtm-shadowing)
- **[Known Issues](./advanced/known-issues.md)** — Current bugs and workarounds

## Debug Tools

- **[useLayerDebugInfo](./debug/use-layer-debug-info.md)** — Live layer-tree introspection hook
- **[LayerDebugTree](./debug/layer-debug-tree.md)** — Visual debug overlay component

## API Reference

- **[CanvasAdapterModule](./api/canvas-adapter-module.md)** — Global text/line/symbol scale
- **[Types](./api/types.md)** — Shared TypeScript types
- **[createMapHandle / createMapHandleRegistry](./api/create-map-handle.md)** — Non-React factories for imperative map control
- **[Mercator Math](./api/mercator-math.md)** — Non-worklet Mercator projection & tile utilities
- **[enrichCoordinatesWithElevation](./api/enrich-coordinates.md)** — Batch elevation enrichment for coordinate arrays
- **[GNSS Track-Recording Filter](./api/gnss.md)** — Native GNSS position recording with DEM altitude

## Resources

- **[Naming conventions and terminology](./NAMING_TERMINOLOGY.md)** — Inclusive language conventions used throughout the project
- **[Example App](https://github.com/jhotadhari/react-native-mapsforge-vtm/tree/main/example)** — **runnable examples** covering layers, map controls, gestures, and API utilities (`yarn example android`)

- **[Changelog](../CHANGELOG.md)** — Version history
