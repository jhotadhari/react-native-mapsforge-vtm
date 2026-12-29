# enrichCoordinatesWithElevation()

Batch elevation enrichment for coordinate arrays using SRTM HGT data.
Groups coordinates by 1°×1° tile, preloads tiles in windows, and writes
elevation into every coordinate's third element (`c[2]`).

> **Prerequisite:** HGT elevation data must be present on the device.
> The example app uses SRTM3 data from **SE19.zip** (southern Peru /
> western Bolivia, lat [-21, -17], lng [-72, -67]). Download from
> [viewfinderpanoramas.org](https://viewfinderpanoramas.org/Coverage%20map%20viewfinderpanoramas_org3.htm)
> and extract to `/sdcard/Download/test-data/hgt`.

```tsx
import { enrichCoordinatesWithElevation } from 'react-native-mapsforge-vtm';
import type { ElevationAPI } from 'react-native-mapsforge-vtm';
```

## Basic usage

```tsx
import { useCallback } from 'react';
import {
  useMap,
  enrichCoordinatesWithElevation,
} from 'react-native-mapsforge-vtm';
import type { ElevationAPI } from 'react-native-mapsforge-vtm';

const MyComponent = () => {
  const {
    getAltitudeAtPosition,
    hasDataAtPosition,
    setCacheCapacity,
    isTileCached,
  } = useMap();

  const enrich = useCallback(async (coords: number[][]) => {
    // Ensure every coordinate has a third element for elevation
    for (const c of coords) c[2] = 0;

    const api: ElevationAPI = {
      getAltitudeAtPosition: async (lng, lat) => {
        try { return await getAltitudeAtPosition(lng, lat); }
        catch { return null; }
      },
      hasDataAtPosition: async (lng, lat) => {
        try { return await hasDataAtPosition(lng, lat); }
        catch { return false; }
      },
      setCacheCapacity: async (cap) => { await setCacheCapacity(cap); },
      isTileCached: async (lng, lat) => {
        try { return await isTileCached(lng, lat); }
        catch { return false; }
      },
    };

    await enrichCoordinatesWithElevation(coords, api, {
      onProgress: (f) => console.log(`${Math.round(f * 100)}%`),
      maxCacheCapacity: 50,
    });

    // coords now enriched — c[2] contains elevation in metres
  }, [getAltitudeAtPosition, hasDataAtPosition, setCacheCapacity, isTileCached]);

  return /* ... */;
};
```

## ElevationAPI

The bridge interface the library needs to perform enrichment. Wire it from
`useMap()` as shown above — each method maps directly to a `useMap()` bridge
function, with the error-handling strategy described below.

| Method | Throws? | Purpose |
|---|---|---|
| `getAltitudeAtPosition(lng, lat)` | Catches → `null` | Get bilinearly-interpolated elevation in metres. Triggers a background preload on cache miss — the library handles all retry/fencing logic, so pass the raw bridge function, **not** a retry-wrapped version. |
| `hasDataAtPosition(lng, lat)` | Catches → `false` | Returns `true` if an HGT file exists covering the position, regardless of whether its data is cached. No I/O, no preload. When `false` the tile is ocean/missing — the library skips it entirely. |
| `isTileCached?(lng, lat)` | Catches → `false` | Returns `true` if the HGT tile is currently in the LRU cache. Never triggers a preload. Unlike `getAltitudeAtPosition` this is unambiguous — `false` always means "not cached", never "cached but void pixel". Optional but strongly recommended; the fence falls back to `getAltitudeAtPosition` sampling without it. |
| `setCacheCapacity?(capacity)` | **Throws** | Resize the native LRU cache. Optional — when absent the window size is capped at the compile-time default (10 tiles). Must **throw** on failure (config command, must not fail silently). |

## EnrichCoordinatesOptions

| Option | Default | Description |
|---|---|---|
| `maxCacheCapacity` | `50` | Upper bound for the capacity of the native tile cache during enrichment. The capacity is only raised to `min(maxCacheCapacity, batchSize + 10)`. |
| `batchSize` | `4` | Number of 1°×1° tiles that are loaded and processed at a time. Larger batches wait less often, but keep more tiles in the cache at once. |
| `keepCacheCapacity` | `false` | When `true` the elevated cache capacity is NOT restored to the compile-time default (10) after enrichment. Use when you expect to run enrichment again soon — keeping tiles warm avoids redundant disk reads. |
| `onProgress` | — | Called after each window completes with the overall fraction (0–1). Suitable for driving a progress bar. |
| `signal` | — | `AbortSignal`. When aborted, enrichment stops at the next window boundary. Coordinates enriched so far are preserved — it does not roll back. |
| `fallbackElevation` | `0` | Elevation value assigned to coordinates whose tile has no HGT data (ocean, missing coverage). Set to `null` to leave those coordinates untouched. |
| `interpolateMissing` | `false` | When `true`, coordinates that received the fallback elevation (no-data tiles, void pixels, fence timeouts) are filled by interpolating from neighbouring valid elevations instead. Bounded runs (valid anchor on both sides) get linear interpolation along the track (cumulative haversine distance); leading/trailing runs get the nearest valid elevation. Fully missing tracks stay at the fallback. Skipped when enrichment is aborted. |
| `interpolateMaxGapMeters` | `Infinity` | Along-track distance cap (metres) between the two valid anchors of a missing run. Runs spanning a larger gap keep the fallback — prevents fabricating a plausible-looking profile across large data gaps (e.g. DEM coverage missing for half a track). Only applies when `interpolateMissing` is `true`. |

## Return value

Mutates `coords` **in place** (sets `c[2]` on every coordinate) and returns the
same array for chaining. Coordinates in tiles without HGT coverage (ocean,
missing data) are left unchanged.

## Replacing HGT files

HGT files are memory-mapped while their tile is cached. Don't overwrite or
truncate a file in place while the app may be reading it: that can crash the
process. Write the new version to another file and rename it over the old one.

## How it works

The function uses a windowed three-phase flow so the operation works correctly
even when the native LRU cache is smaller than the tile set:

1. **Group** — coordinates are grouped by 1°×1° SRTM tile. Tiles without HGT
   coverage are filtered out via `hasDataAtPosition`.
2. **Cache sizing** — the LRU cache is raised to
   `min(maxCacheCapacity, batchSize + 10)` (or capped at the compile-time default of 10 if `setCacheCapacity` is absent).
   A window has `batchSize` tiles, so it always fits into the cache together
   with the tiles that were there before.
3. **Per-window loop:**
   - **Phase 1 — Trigger:** fire `getAltitudeAtPosition` for every tile in the
     window, queuing background preloads on the native `PRELOAD_EXECUTOR`.
   - **Phase 2 — Fence:** poll every tile via `isTileCached` until all are
     loaded or the adaptive timeout expires. Re‑triggers preloads for
     stragglers. The timeout scales with window size and accounts for I/O
     throughput (~500 ms/tile).
   - **Phase 3 — Collect:** all tiles are guaranteed cached — every
     `getAltitudeAtPosition` call is a sub‑millisecond cache hit.
     Each coordinate gets its own bilinearly‑interpolated elevation
     rather than a single per‑tile representative value. Void pixels
     return `null` and leave the coordinate unchanged.
4. **Teardown** — the LRU cache capacity is restored to its compile-time
   default (10) in `finally`, unless `keepCacheCapacity` was set.
5. **Interpolation (optional)** — with `interpolateMissing`, coordinates
   that received the fallback elevation are filled from their nearest
   valid neighbours in original track order (see the option docs for the
   exact rules). Skipped when enrichment was aborted.

## See also

- **[ElevationReader](#)** — Native-side elevation infrastructure (two-level cache, preload executors, debounced preload)
- **[useMap()](../hooks/use-map.md)** — Bridge methods (`getAltitudeAtPosition`, `hasDataAtPosition`, `isTileCached`, `setCacheCapacity`)
