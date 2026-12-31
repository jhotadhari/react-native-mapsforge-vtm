import { codegenNativeComponent } from 'react-native';
import type {
	Double,
	DirectEventHandler,
	Int32,
} from 'react-native/Libraries/Types/CodegenTypes';
import type { ViewProps } from 'react-native';
import type { Dispatch, SetStateAction } from 'react';

/*
 * Type should be redeclared because of codegen ts parser doesn't allow imported type
 * [comments](https://github.com/reactwg/react-native-new-architecture/discussions/91#discussioncomment-4282452)
 *
 * Mirrors geojson's `Position` ( `[ lng, lat, alt? ]` ), but using `Double` as required by codegen.
 */
type Position = ReadonlyArray<Double>;

export interface MapEventResponse {
	zoomLevel?: Double;
	bearing?: Double;
	tilt?: Double;
	center?: Double[]; // type Position - named aliases aren't resolved for event payloads by codegen.
	viewportWidth?: Double;
	viewportHeight?: Double;
	tileSize?: Double;
}

interface ErrorWithErrorMsg {
	errorMsg: string;
}

/**
 * One hit of the map-level tap aggregation (see the native HitTestLayer).
 * `manager` identifies the LayerManager that produced it ("paths",
 * "shapes", "markers", "paths_colorramp", …); the remaining fields are
 * the manager's own hitTestEntry payload (paths/ramps: distance +
 * nearestPoint; markers: distance + position + markerLayerUuid).
 */
export interface MapTapHit {
	manager: string;
	uuid: string;
	index?: Int32;
	distance?: Double;
	position?: Position;
	nearestPoint?: Position;
	eventPosition?: Position;
	markerLayerUuid?: string;
	event?: string;
}

export interface TapEventResponse {
	lng: Double;
	lat: Double;
	x: Double;
	y: Double;
	/**
	 * JSON-serialized Array<MapTapHit> — codegen cannot type arrays of
	 * objects in event payloads, so the native side serializes to a
	 * string. Consumers parse with JSON.parse(hits ?? '[]').
	 */
	hits?: string;
}

// Reuse the same shape for longPress (codegen can't follow type aliases across
// interfaces, so we declare a separate interface with the same fields).
export interface LongPressEventResponse {
	lng: Double;
	lat: Double;
	x: Double;
	y: Double;
	hits?: string;
}

// Codegen limitation: nested objects become ReadableMap on the Java side
// but need flat interfaces here.  The public TS API (GnssFilterOptions in
// index.tsx) wraps this with the nested altitude struct.
export interface GnssFilterNativeProps {
	minDistanceMeters: Double;
	minTimeSec: Double;
	minAccuracyMeters: Double;
	provider: string; // 'satellite' | 'network'
	altitudeSource: string; // 'dem-only' | 'gnss-only' | 'dem-preferred' | 'gnss-preferred'
}

export interface GnssPosition {
	lng: Double;
	lat: Double;
	altitude: Double | null;
	/** Raw GNSS altitude, independent of the filter's altitudeSource. */
	gnssAltitude: Double | null;
	/** Which source actually resolved `altitude`: `'dem'` (ElevationReader
	 * cache hit), `'gnss'` (raw fix altitude), or `'none'` (no altitude
	 * available). */
	elevationSource: 'dem' | 'gnss' | 'none';
	bearing: Double;
	accuracy: Double;
	speed: Double;
	timestamp: Double;
}

export interface DeviceAzimuth {
	/** Compass azimuth (degrees 0-360 clockwise from magnetic north) of
	 * the device's facing direction, whole degrees. */
	azimuth: Double;
}

interface MapViewProps extends ViewProps {
	width?: Double;
	height?: Double;
	center?: Position;
	zoomLevel?: Double;
	zoomMin?: Double;
	zoomMax?: Double;
	moveEnabled?: boolean;
	tiltEnabled?: boolean;
	rotationEnabled?: boolean;
	zoomEnabled?: boolean;
	tilt?: Double;
	minTilt?: Double;
	maxTilt?: Double;
	bearing?: Double;
	minBearing?: Double;
	maxBearing?: Double;
	roll?: Double;
	minRoll?: Double;
	maxRoll?: Double;
	emitsMapUpdateEvents: boolean;
	/** Enables the device-compass sensor and onDeviceAzimuth events. */
	compassEnabled?: boolean;
	/** 3D: draws the ground with its heights. */
	terrainEnabled?: boolean;
	/** The map becomes a globe when zoomed out, also without terrain. */
	globeEnabled?: boolean;
	/** With terrain: how many times as high mountains are drawn. */
	heightMultiplier?: Double;
	/** With terrain: folder with the elevation files. Without, the ground is even. */
	terrainHgtDirPath?: string;
	onMapCreated?: DirectEventHandler<Readonly<{}>> | null;
	onMapUpdate?: DirectEventHandler<Readonly<MapEventResponse>> | null;
	onPause?: DirectEventHandler<Readonly<MapEventResponse>> | null;
	onResume?: DirectEventHandler<Readonly<MapEventResponse>> | null;
	onError?: DirectEventHandler<Readonly<ErrorWithErrorMsg>> | null;
	onTap?: DirectEventHandler<Readonly<TapEventResponse>> | null;
	onLongPress?: DirectEventHandler<Readonly<LongPressEventResponse>> | null;
	onDeviceAzimuth?: DirectEventHandler<Readonly<DeviceAzimuth>> | null;
	/** Memory runs low while terrain or globe are shown: time to switch them off. */
	onTerrainLowMemory?: DirectEventHandler<Readonly<{}>> | null;
	/**
	 * Fired when an anchor view is added or removed under the map's wrapper
	 * View (includes pure reorders that bypass every React commit hook).
	 */
	onAnchorsChanged?: DirectEventHandler<Readonly<{}>> | null;
}

export type MapContainerProps = {
	children?: React.ReactNode;
	nativeNodeHandle?: null | number;
	setNativeNodeHandle?: null | Dispatch<SetStateAction<number | null>>;
	width?: null | MapViewProps['width'];
	height?: null | MapViewProps['height'];
	center?: MapViewProps['center'];
	zoomLevel?: MapViewProps['zoomLevel'];
	zoomMin?: MapViewProps['zoomMin'];
	zoomMax?: MapViewProps['zoomMax'];
	moveEnabled?: MapViewProps['moveEnabled'];
	tiltEnabled?: MapViewProps['tiltEnabled'];
	rotationEnabled?: MapViewProps['rotationEnabled'];
	zoomEnabled?: MapViewProps['zoomEnabled'];
	tilt?: MapViewProps['tilt'];
	minTilt?: MapViewProps['minTilt'];
	maxTilt?: MapViewProps['maxTilt'];
	bearing?: MapViewProps['bearing'];
	minBearing?: MapViewProps['minBearing'];
	maxBearing?: MapViewProps['maxBearing'];
	roll?: MapViewProps['roll'];
	minRoll?: MapViewProps['minRoll'];
	maxRoll?: MapViewProps['maxRoll'];
	emitsMapUpdateEvents?: null | MapViewProps['emitsMapUpdateEvents'];
	compassEnabled?: MapViewProps['compassEnabled'];
	onMapUpdate?: MapViewProps['onMapUpdate'];
	onPause?: MapViewProps['onPause'];
	onResume?: MapViewProps['onResume'];
	onError?: MapViewProps['onError'];
	onTap?: MapViewProps['onTap'];
	onLongPress?: MapViewProps['onLongPress'];
	onDeviceAzimuth?: MapViewProps['onDeviceAzimuth'];
	terrainEnabled?: MapViewProps['terrainEnabled'];
	globeEnabled?: MapViewProps['globeEnabled'];
	heightMultiplier?: MapViewProps['heightMultiplier'];
	terrainHgtDirPath?: null | MapViewProps['terrainHgtDirPath'];
	onTerrainLowMemory?: MapViewProps['onTerrainLowMemory'];
	onAnchorsChanged?: MapViewProps['onAnchorsChanged'];
};

export default codegenNativeComponent<MapViewProps>('MapsforgeVtmView');
