# LayerHillshading

Renders shaded-relief tiles from digital elevation model (DEM) data in HGT
format. Uses vtm's `HillshadingTileSource` and configurable shading algorithms.

## Props

| Prop | Type | Default | Description |
|---|---|---|---|
| `hgtDirPath` | `"/${string}" \| "content://${string}"` | — | Directory containing `.hgt` files |
| `algorithm` | `ShadingAlgorithm` | `'simple'` | Shading algorithm type |
| `algorithmOptions` | `ShadingAlgorithmOptions` | defaults | Algorithm-specific parameters |
| `enabledZoomMin` | `number` | `0` | Minimum zoom at which shading is visible |
| `enabledZoomMax` | `number` | `22` | Maximum zoom at which shading is visible |
| `recycleEvictedBitmaps` | `boolean` | `false` | Recycle evicted shading bitmaps right away instead of leaving their memory to the garbage collector, and share one size-limited cache between the loader threads of the layer |
| `hgtMemoryCacheMaxMb` | `number` | `0` | Limit of that cache in MB, only together with `recycleEvictedBitmaps`. `0`: 1/10 of the Java heap limit. Bitmaps in use may exceed it for a moment |
| `onCreate` | `(response: ResponseBase) => void` | — | Fires after the native layer is created |
| `onRemove` | `(response: ResponseBase) => void` | — | Fires after the layer is removed |
| `onChange` | `(response: ResponseBase) => void` | — | Fires on prop changes |
| `onError` | `(err: ErrorBase) => void` | — | Fires on native errors |

## Test data

The example app and development workflow use SRTM3 data from **SE19.zip**
(southern Peru / western Bolivia, lat [-21, -17], lng [-72, -67]).
Download from [viewfinderpanoramas.org](https://viewfinderpanoramas.org/Coverage%20map%20viewfinderpanoramas_org3.htm)
and extract the `.hgt` files to `/sdcard/Download/test-data/hgt` on the device.

## Shading algorithms

Available algorithms (from vtm's `ShadingAlgorithm`):

```tsx
type ShadingAlgorithm =
  | 'simple'
  | 'simple_combined'
  | 'simple_with_slope'
  | 'simple_with_slope_combined'
  | 'color_relief'
  | 'color_relief_combined'
  | 'color_relief_with_slope_combined';
```

Each algorithm takes options like `lightAzimuth`, `lightElevation`,
`slopeFactor`, `exaggeration` — see `ShadingAlgorithmOptions` in the
library's TypeScript types.

## HGT data

HGT files follow the SRTM naming convention: `N52E013.hgt`. The layer scans
`hgtDirPath` for matching files and reads elevation data as needed.

You can get HGT files at 3 arc-second resolution from
[viewfinderpanoramas.org](https://viewfinderpanoramas.org/dem3.html).

Tiles with 3 arc seconds (1201 × 1201) and with 1 arc second (3601 × 3601) work,
also mixed in one folder. They can be inside `.zip` files, also in folders inside
the zip. Unpacked files are faster to read and take less memory. For altitude
and 3D terrain, a tile that is there both ways is read from the unpacked file.

## 1 arc second and `isHqEnabled`

With `AdaptiveClasyHillShading`, `isHqEnabled` (default `true`) softens the
shading when zoomed in far, by doubling the resolution of the elevation data.
For a tile with 1 arc second that is a bitmap of about 52 MB, so it is left out
for such tiles. It is decided for each tile.

`isHqEnabled1ArcSec: true` in `shadingAlgorithmOptions` doubles them too, at four
times the memory. It has no effect with `isHqEnabled: false`. If you set
`cacheDirChild` yourself, make this option part of the name.

## Memory

`setHillshadingMemoryDefaults({ recycleEvictedBitmaps, hgtMemoryCacheMaxMb })`
sets the defaults of these two props for all hillshading layers of the app.
Call it before the layers mount.

## Note: separate from MapContainer's hgtDirPath

`LayerHillshading`'s `hgtDirPath` is **independent** of `MapContainer`'s
`hgtDirPath`. The former drives visual shading; the latter enables point
altitude queries via `useMap().getAltitudeAtPosition()`. If you need both,
set both props.

## Example

```tsx
import { MapContainer, LayerMapsforge, LayerHillshading } from 'react-native-mapsforge-vtm';

const App = () => (
  <MapContainer center={[13.405, 52.52]} zoomLevel={12}>
    <LayerMapsforge
      mapFile="/storage/emulated/0/maps/berlin.map"
      renderTheme="OSMARENDER"
    />
    <LayerHillshading
      hgtDirPath="/storage/emulated/0/hgt/"
      algorithm="simple_combined"
    />
  </MapContainer>
);
```

## See also

- **[LayerMapsforge](./layer-mapsforge.md)** — Vector map layer (usually paired with hillshading)
- **[MapContainer](./map-container.md)** — `hgtDirPath` for point altitude queries
