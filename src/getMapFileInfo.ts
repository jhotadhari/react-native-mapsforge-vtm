/**
 * Internal dependencies
 */
import LayerMapsforgeModule, {
	type MapFileInfo,
} from './NativeModules/NativeLayerMapsforge';

/**
 * Reads the area and other header data of a mapsforge `.map` file, without a
 * map view or layer. `mapFile` is an absolute path or a `content://` URI.
 * `bbox` is `[ west, south, east, north ]`. Rejects when the file can't be
 * read or is not a map file.
 */
export const getMapFileInfo = (mapFile: string): Promise<MapFileInfo> =>
	LayerMapsforgeModule.getMapFileInfo({ mapFile });
