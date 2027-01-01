# MapContainer

The root Fabric view that hosts the vtm map rendering engine. Every other
component (`LayerMapsforge`, `LayerPath`, `LayerMarker`, etc.) must be a
child of `MapContainer`.

## Props

### Position & viewport

| Prop | Type | Default | Description |
|---|---|---|---|
| `center` | `Position` (`[lng, lat, alt?]`) | `[0, 0]` | Initial map center |
| `zoomLevel` | `number` | `1` | Initial zoom level (integer) |
| `width` | `number` | screen width | Map width in dp |
| `height` | `number` | `1` | Map height in dp |

### Zoom bounds

| Prop | Type | Default | Description |
|---|---|---|---|
| `zoomMin` | `number` | `0` | Minimum allowed zoom level |
| `zoomMax` | `number` | `22` | Maximum allowed zoom level |

### Interaction toggles

| Prop | Type | Default | Description |
|---|---|---|---|
| `moveEnabled` | `boolean` | `true` | Allow panning |
| `tiltEnabled` | `boolean` | `true` | Allow tilt (two-finger vertical drag) |
| `rotationEnabled` | `boolean` | `true` | Allow rotation (two-finger twist) |
| `zoomEnabled` | `boolean` | `true` | Allow pinch-zoom |

### Viewport values & bounds

Set initial tilt, bearing, or roll values, and constrain their ranges:

| Prop | Type | Default | Range |
|---|---|---|---|
| `tilt` / `minTilt` / `maxTilt` | `number` | `0` / `0` / `65` | degrees from vertical |
| `bearing` / `minBearing` / `maxBearing` | `number` | `0` / `-360` / `360` | degrees clockwise from north |
| `roll` / `minRoll` / `maxRoll` | `number` | `0` / `-30` / `30` | degrees of roll |

### 3D terrain and globe

| Prop | Type | Default | Description |
|---|---|---|---|
| `terrainEnabled` | `boolean` | `false` | Draws the ground with its heights. Everything that lies on the map (tiles, hillshading, paths, shapes) follows it; labels and markers stand on it and are hidden behind mountains. |
| `globeEnabled` | `boolean` | `false` | Below about zoom 5 the map is a globe, with or without terrain. Needs a layer that has tiles there. |
| `heightMultiplier` | `number` | `1` | With terrain: draws mountains this many times as high, 1 is true to scale. Use a positive number. Elevations that you query stay true. |
| `terrainHgtDirPath` | `string \| null` | — | With terrain: folder with the `.hgt` files. Without it the ground is even. Independent of `hgtDirPath`. |
| `onTerrainLowMemory` | `() => void` | — | The device runs low on memory while terrain or globe are shown. Switch them off, otherwise Android may stop the app. Checked every 5 seconds, sent once until the app is resumed or they are switched on again. |

- The props don't tilt the map: use `tilt` or `useMap().easeTo({ tilt: 50 })`.
- Terrain and globe together take about 100 MB of graphics memory after the
  start, and about 40 to 90 MB more than without them in the same movements
  (measured on a phone with vector maps). A tilted map takes the most graphics
  memory, also without terrain. The textures of the ground are freed when the
  props are switched off, and while the app is paused.
- Buildings are not drawn with terrain, nor on the globe.
- A globe without terrain costs nothing while zoomed in: up from about zoom 7 the
  map is drawn as without it.
- Hit tests (`onTap` hits, `onPress` of layers) measure the distance on the
  screen, and don't find what is hidden.
- [Mercator math](../api/mercator-math.md) and the reanimated overlays don't
  know heights nor the globe.
- [`LayerScreenLine`](./layer-screen-line.md) runs along the ground, and is faint
  where it is hidden.
- [`TerrainCursor`](./terrain-cursor.md) lays a cursor on the ground at the
  center of the map.

### Events

Events are direct Fabric view props — your handler receives a
`NativeSyntheticEvent<T>`. Read fields from `event.nativeEvent`, not the
event itself.

| Prop | Type | Description |
|---|---|---|
| `onMapUpdate` | `(e: NativeSyntheticEvent<MapEventResponse>) => void` | Map position changed (pan, zoom, tilt, etc.). Fires every vtm frame at 60fps with all position fields always present. |
| `onPause` | `(e: NativeSyntheticEvent<MapEventResponse>) => void` | Map paused (activity lifecycle) |
| `onResume` | `(e: NativeSyntheticEvent<MapEventResponse>) => void` | Map resumed |
| `onError` | `(e: NativeSyntheticEvent<{ errorMsg: string }>) => void` | Native error occurred |
| `onTap` | `(e: NativeSyntheticEvent<TapEventResponse>) => void` | Single tap on the map (not on a marker/path) |
| `onLongPress` | `(e: NativeSyntheticEvent<LongPressEventResponse>) => void` | Long press on the map |
| `onMapCreated` | `() => void` | Internal — fires when the native `MapView` is ready |
| `emitsMapUpdateEvents` | `boolean` | `true` if `onMapUpdate` set | Enable/disable position events. When `false`, the native side stops emitting `onMapUpdate` entirely, saving bridge bandwidth when no consumer is listening. |

### State lifting

| Prop | Type | Description |
|---|---|---|
| `nativeNodeHandle` | `number \| null` | Native view handle — lift up for use outside the map tree |
| `setNativeNodeHandle` | `Dispatch<SetStateAction<number \| null>>` | State setter for the handle |

These let components **outside** `MapContainer`'s children call
`useMap(nativeNodeHandle)`:

```tsx
const [handle, setHandle] = useState<number | null>(null);

return (
  <>
    <MapContainer nativeNodeHandle={handle} setNativeNodeHandle={setHandle}>
      {/* layers */}
    </MapContainer>
    <Toolbar mapHandle={handle} />   {/* calls useMap(handle) */}
  </>
);
```

### Elevation / HGT

| Prop | Type | Default | Description |
|---|---|---|---|
| `hgtDirPath` | `string \| null` | `null` | Path to HGT directory for altitude queries via `useMap().getAltitudeAtPosition()` |

This is separate from `LayerHillshading`'s `hgtDirPath`.

### GNSS track-recording

GNSS is no longer a map-view concern — it is owned by the
application-scoped **`GnssModule`** TurboModule (device events
`onGnssLive` / `onGnssPosition`), so the listener survives the map view
(background track recording). See
**[GNSS module](../api/gnss.md)** for the module API and the filter
config fields.

## Example

```tsx
import { MapContainer, LayerBitmapTile } from 'react-native-mapsforge-vtm';

const App = () => (
  <MapContainer
    center={[13.405, 52.52]}
    zoomLevel={12}
    zoomMin={2}
    zoomMax={18}
    width={400}
    height={600}
    tiltEnabled={false}
    onTap={(e) => {
      const { lng, lat } = e.nativeEvent;
      console.log(`Tapped at ${lng.toFixed(4)}, ${lat.toFixed(4)}`);
    }}
  >
    <LayerBitmapTile
      url="https://tile.openstreetmap.org/{Z}/{X}/{Y}.png"
      zoomMax={18}
    />
  </MapContainer>
);
```

## See also

- **[useMap()](../hooks/use-map.md)** — Imperative map control
- **[createMapHandle()](../api/create-map-handle.md)** — Non-hook factory for imperative map control
- **[GNSS filter](../api/gnss.md)** — GNSS track-recording configuration
- **[Layer Ordering](../advanced/layer-ordering.md)** — How z-order works
- **[Quick Start](../getting-started/quick-start.md)** — First-map walkthrough
