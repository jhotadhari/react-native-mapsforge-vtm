import { useContext, type ReactNode } from 'react';
import TerrainCursorView from '../NativeViews/TerrainCursorViewNativeComponent';
import MapHandleContext from '../context/MapHandleContext';

export type TerrainCursorProps = {
	/** Of the map. Only needed outside of the MapContainer. */
	nativeNodeHandle?: null | number;
	/** What the cursor looks like. Its center is the center of the map. */
	children?: ReactNode;
};

/**
 * Lays its children on the 3D terrain at the center of the map, like a sticker
 * that follows the shape of the ground. While there is no terrain it is an
 * ordinary view: place it over the center of the map.
 */
const TerrainCursor = ({ nativeNodeHandle, children }: TerrainCursorProps) => {
	const { nativeNodeHandle: handleFromContext } =
		useContext(MapHandleContext);
	return (
		<TerrainCursorView
			mapHandle={nativeNodeHandle ?? handleFromContext ?? 0}
			pointerEvents="none"
		>
			{children}
		</TerrainCursorView>
	);
};

export default TerrainCursor;
