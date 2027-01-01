import type { TurboModule } from 'react-native';
import { TurboModuleRegistry } from 'react-native';
import type { Double, Int32 } from 'react-native/Libraries/Types/CodegenTypes';

/*
 * Type should be redeclared because of codegen ts parser doesn't allow imported type
 * [comments](https://github.com/reactwg/react-native-new-architecture/discussions/91#discussioncomment-4282452)
 *
 * Mirrors geojson's `Position` ( `[ lng, lat, alt? ]` ), but using `Double` as required by codegen.
 */
type Position = ReadonlyArray<Double>;

export interface ModuleParams {
	width: null | Double;
	height: Double;
	center: Position;
	zoomLevel: Double;
	zoomMin: Double;
	zoomMax: Double;
	moveEnabled: boolean;
	tiltEnabled: boolean;
	rotationEnabled: boolean;
	zoomEnabled: boolean;
	tilt: Double;
	minTilt: Double;
	maxTilt: Double;
	bearing: Double;
	minBearing: Double;
	maxBearing: Double;
	roll: Double;
	minRoll: Double;
	maxRoll: Double;
	emitsMapUpdateEvents: null | boolean;
	emitsHardwareKeyUp: ReadonlyArray<string>;
	compassEnabled: boolean;
	tileSize?: Double;
	density?: Double;
}

export interface ReorderLayersParams {
	nativeNodeHandle: Int32;
	layerUuids: ReadonlyArray<string>;
}

export interface EnumerateAnchorsParams {
	nativeNodeHandle: Int32;
}

export interface EnumerateAnchorsResponse {
	// Anchor uids in committed tree order (bottom → top of the stack).
	anchors: ReadonlyArray<string>;
}

export interface AnimateToParams {
	nativeNodeHandle: Int32;
	// Ignored when `bounds` is set.
	center?: Position;
	zoomLevel?: Double;
	bearing?: Double;
	tilt?: Double;
	roll?: Double;
	// GeoJSON bbox: [ west, south, east, north ]. Takes priority over center/zoomLevel/bearing/
	// tilt/roll, and resets bearing/tilt/roll to 0 -- mirrors vtm's own MapPosition.setByBoundingBox.
	bounds?: ReadonlyArray<Double>;
	boundsPaddingPx?: Double;
	// Milliseconds. 0 (the default) jumps instantly.
	duration?: Double;
	// One of vtm's org.oscim.utils.animation.Easing.Type names, case-insensitive
	// (e.g. 'linear', 'sine_inout', 'expo_out'). Defaults to 'linear'.
	easing?: string;
}

export interface GetPositionParams {
	nativeNodeHandle: Int32;
}

export interface SetNativeBufferPoolLimitParams {
	maxBytes: Int32;
}

export interface SetHillshadingMemoryDefaultsParams {
	recycleEvictedBitmaps?: boolean;
	hgtMemoryCacheMaxMb?: Double;
}

export interface PruneTileMemoryCacheParams {
	nativeNodeHandle: Int32;
	maxTiles: Int32;
}

export interface ClearTileMemoryCacheParams {
	nativeNodeHandle: Int32;
}

export interface GetPositionResponse {
	center: Position;
	zoomLevel: Double;
	bearing: Double;
	tilt: Double;
	roll: Double;
}

export interface TriggerParams {
	nativeNodeHandle: Int32;
	x: Double;
	y: Double;
	strategy?: string;
}

export interface SetHgtDirPathParams {
	nativeNodeHandle: Int32;
	hgtDirPath: string;
}

export interface GetAltitudeAtPositionParams {
	nativeNodeHandle: Int32;
	lng: Double;
	lat: Double;
}

export interface GetAltitudeAtPositionResponse {
	altitude: Double | null;
}

export interface HasDataAtPositionParams {
	nativeNodeHandle: Int32;
	lng: Double;
	lat: Double;
}

export interface HasDataAtPositionResponse {
	hasData: boolean;
}

export interface IsTileCachedParams {
	nativeNodeHandle: Int32;
	lng: Double;
	lat: Double;
}

export interface IsTileCachedResponse {
	cached: boolean;
}

export interface SetCacheCapacityParams {
	nativeNodeHandle: Int32;
	capacity: Int32;
}

export interface GetDebugLayerDumpParams {
	nativeNodeHandle: Int32;
}

export interface DebugLayerInfo {
	zIndex: Int32;
	className: string;
	simpleName: string;
	uuid: string | null;
	isJsManaged: boolean;
	enabled: boolean;
}

export interface GetDebugLayerDumpResponse {
	nativeNodeHandle: Int32;
	totalLayers: Int32;
	jsManagedCount: Int32;
	pendingMutations: Int32;
	layers: ReadonlyArray<DebugLayerInfo>;
	/** Self-check: did the last applied plan match the actual stack? */
	appliedMatchesExpected: boolean | null;
	expectedUuids: ReadonlyArray<string> | null;
	appliedUuids: ReadonlyArray<string> | null;
	/** JS-managed layers on the map but absent from the plan (diagnostic). */
	notInPlanCount: Int32 | null;
}

export interface Spec extends TurboModule {
	getConstants(): ModuleParams;
	reorderLayers(params: ReorderLayersParams): Promise<void>;
	/**
	 * Returns the uids of all committed anchor views under the map's wrapper
	 * View, in tree order. This is the authoritative source of the React
	 * tree order for the layer scene.
	 */
	enumerateAnchors(
		params: EnumerateAnchorsParams
	): Promise<EnumerateAnchorsResponse>;
	animateTo(params: AnimateToParams): Promise<void>;
	getPosition(params: GetPositionParams): Promise<GetPositionResponse>;
	/**
	 * Prune the in-memory tile caches of all tile layers to at most
	 * maxTiles tiles per layer. Tiles farthest from the current map
	 * position are evicted first. On-disk caches (mapsforge files,
	 * mbtiles, hillshading, downloaded raster tiles) are untouched.
	 */
	pruneTileMemoryCache(params: PruneTileMemoryCacheParams): Promise<void>;
	/**
	 * Clear the in-memory tile caches of all tile layers (bitmaps and
	 * GL resources). A visible map loads its tiles again, a paused one
	 * when it is resumed. On-disk caches are untouched.
	 */
	clearTileMemoryCache(params: ClearTileMemoryCacheParams): Promise<void>;
	triggerEvent(params: TriggerParams): void;
	setHgtDirPath(params: SetHgtDirPathParams): Promise<void>;
	getAltitudeAtPosition(
		params: GetAltitudeAtPositionParams
	): Promise<GetAltitudeAtPositionResponse>;

	hasDataAtPosition(
		params: HasDataAtPositionParams
	): Promise<HasDataAtPositionResponse>;

	isTileCached(params: IsTileCachedParams): Promise<IsTileCachedResponse>;

	setCacheCapacity(params: SetCacheCapacityParams): Promise<void>;

	/**
	 * Process-wide (all maps): cap the bytes vtm's NativeBufferPool keeps
	 * pooled between frames. On Android direct buffers live on the Java
	 * heap; the pool is peak-hold by default (unlimited). Negative → 0.
	 */
	setNativeBufferPoolLimit(
		params: SetNativeBufferPoolLimitParams
	): Promise<void>;

	/**
	 * Process-wide defaults for the opt-in hillshading HGT bitmap memory
	 * handling (see LayerHillshading recycleEvictedBitmaps /
	 * hgtMemoryCacheMaxMb). Read when a hillshading layer is created.
	 */
	setHillshadingMemoryDefaults(
		params: SetHillshadingMemoryDefaultsParams
	): Promise<void>;

	/**
	 * Process-wide: release all pooled (unused) native buffers at the end
	 * of the next rendered frame (GL thread).
	 */
	trimNativeBufferPool(): Promise<void>;

	/**
	 * Returns a JSON dump of all layers currently on the map, including both
	 * JS-managed and vtm-internal layers, with their z-indices, class names,
	 * uuids, and enabled state.  Useful for debugging layer ordering issues.
	 */
	getDebugLayerDump(
		params: GetDebugLayerDumpParams
	): Promise<GetDebugLayerDumpResponse>;

	/**
	 * Installs the __getMapPositionSynchronizables global JSI function on the React Native JS
	 * on the React Native JS runtime.  Called once per process from the
	 * JS thread during useMapPosition() initialization.  Idempotent.
	 */
	installMapPositionJSI(params: {}): void;
}

export default TurboModuleRegistry.getEnforcing<Spec>('MapContainer');
