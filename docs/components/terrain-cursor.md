# TerrainCursor

Lays its children on the [3D terrain](./map-container.md#3d-terrain-and-globe)
at the center of the map, like a sticker that follows the shape of the ground.
The map draws it, so it never lags behind while the map moves.

## Props

| Prop | Type | Default | Description |
|---|---|---|---|
| `children` | `ReactNode` | — | What the cursor looks like. The center of the children is the center of the map. |
| `nativeNodeHandle` | `number \| null` | the surrounding map | Handle of the map. Only needed outside of the `MapContainer`. |

## Example

```tsx
<View>
  <MapContainer
    nativeNodeHandle={handle}
    setNativeNodeHandle={setHandle}
    terrainEnabled={true}
    terrainHgtDirPath={hgtDirPath}
    tilt={50}
  />
  <View
    pointerEvents="none"
    style={{ ...StyleSheet.absoluteFill, alignItems: 'center', justifyContent: 'center' }}
  >
    <TerrainCursor nativeNodeHandle={handle}>
      <Image source={cursor} style={{ width: 40, height: 40 }} />
    </TerrainCursor>
  </View>
</View>
```

## Notes

- Seen from above it looks like the children themselves: the same size at every
  zoom, and upright on the screen when the map is turned. Tilted, it is
  distorted by the slope.
- It is drawn over all layers. Where the ground is hidden behind a mountain it is
  faint.
- Without terrain, and until the terrain has loaded, it is an ordinary view.
  That is why it has to be placed over the center of the map.
- When the children change, for example because an image was loaded, the picture
  is taken again. Continuous animations work, but cost a new picture per frame.
- One per map: with several, the last one is shown on the ground.
