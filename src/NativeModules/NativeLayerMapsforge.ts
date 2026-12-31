import type { TurboModule } from 'react-native';
import { TurboModuleRegistry } from 'react-native';
import type { Double, Int32 } from 'react-native/Libraries/Types/CodegenTypes';
import type { ErrorBase, ResponseBase } from '../types';

export const BUILT_IN_THEMES = [
	'DEFAULT',
	'BIKER',
	'MOTORIDER',
	'NEWTRON',
	'OSMARENDER',
	'TRONRENDER',
] as const;

/*
 * Type should be redeclared because of codegen ts parser doesn't allow imported type
 * [comments](https://github.com/reactwg/react-native-new-architecture/discussions/91#discussioncomment-4282452)
 *
 * Mirrors geojson's `Position` ( `[ lng, lat, alt? ]` ), but using `Double` as required by codegen.
 */
type Position = ReadonlyArray<Double>;

// Mirrors geojson's `bbox` member: `[ west, south, east, north ]`. https://datatracker.ietf.org/doc/html/rfc7946#section-5.1
export type Bbox = ReadonlyArray<Double>;

// A selectable overlay sub-option of a RenderStyleOption, e.g. "show contour lines".
export type RenderStyleOverlay = {
	value: string;
	label: string;
};

// One selectable rendering style exposed by a render theme's <stylemenu>, alongside whichever
// overlay sub-options it allows toggling on top of it.
export type RenderStyleOption = {
	value: string;
	label: string;
	// Named isDefault, not default -- `default` is a reserved word in the C++ JSI header that RN's
	// New Architecture codegen generates for this struct, and won't compile as a member name.
	isDefault?: boolean;
	overlays: RenderStyleOverlay[];
};

// Exported because LayerMapsforge.defaults (LayerMapsforge.tsx) is typed with this, and tsc's
// declaration emit needs every type reachable from an exported value to be nameable.
export interface ModuleParams {
	mapFile?: string;
	renderTheme?: string; // one of BUILT_IN_THEMES, or a `/` or `content://` path to a theme XML file.
	renderStyle?: string;
	renderOverlays?: string[];
	hasBuildings?: boolean;
	hasLabels?: boolean;
	enabledZoomMin?: Double;
	enabledZoomMax?: Double;
}

interface CreateLayerParams extends ModuleParams {
	nativeNodeHandle?: Int32;
}

interface RemoveLayerParams {
	nativeNodeHandle: Int32;
	uuid: string;
}

interface CreateSubLayerParams {
	nativeNodeHandle: Int32;
	// The uuid of the already-created main tile layer this sub-layer renders on top of.
	parentUuid: string;
	enabledZoomMin?: Double;
	enabledZoomMax?: Double;
}

interface UpdateEnabledZoomMinMaxParams {
	nativeNodeHandle: Int32;
	uuid: string;
	enabledZoomMin?: Double;
	enabledZoomMax?: Double;
}

interface GetRenderThemeOptionsParams {
	renderTheme: string;
}

export interface LayerMapsforgeResponse extends ResponseBase {
	bbox?: Bbox;
	center?: Position;
	createdBy?: string;
	projectionName?: string;
	comment?: string;
	fileSize?: string;
	fileVersion?: Int32;
	mapDate?: string;
}

// What the header of a `.map` file tells, without creating a layer.
export interface MapFileInfo {
	bbox: Bbox;
	center: Position;
	createdBy?: string;
	projectionName?: string;
	comment?: string;
	fileSize?: string;
	fileVersion?: Int32;
	mapDate?: string;
}

interface GetMapFileInfoParams {
	mapFile: string;
}

export type LayerMapsforgeProps = {
	mapFile?: `/${string}` | `content://${string}`;
	renderTheme?:
		| `/${string}`
		| `content://${string}`
		| (typeof BUILT_IN_THEMES)[number];
	renderStyle?: string;
	renderOverlays?: string[];
	hasBuildings?: boolean;
	hasLabels?: boolean;
	/**
	 * Optional explicit ordering priority for the labels sub-layer, applied
	 * by wrapping it in a ReindexScope with this order. When undefined the
	 * labels stay in the component's own scope (tree position). An explicit
	 * order overrides the enclosing scope's order, so labels can be lifted
	 * above overlays drawn on top of the map layer (e.g. route lines).
	 */
	labelsOrder?: number;
	enabledZoomMin?: number;
	enabledZoomMax?: number;
	onCreate?: null | ((response: LayerMapsforgeResponse) => void);
	onRemove?: null | ((response: ResponseBase) => void);
	onChange?: null | ((response: LayerMapsforgeResponse) => void);
	onError?: null | ((err: ErrorBase) => void);
};

export interface PruneTileMemoryCacheParams {
	nativeNodeHandle: Int32;
	uuid: string;
	maxTiles: Int32;
}

export interface ClearTileMemoryCacheParams {
	nativeNodeHandle: Int32;
	uuid: string;
}

export interface Spec extends TurboModule {
	getConstants(): ModuleParams;
	createLayer(params: CreateLayerParams): Promise<LayerMapsforgeResponse>;
	removeLayer(params: RemoveLayerParams): Promise<string>;
	/**
	 * Prune this layer's in-memory tile cache to at most maxTiles tiles.
	 * Tiles farthest from the current map position are evicted first.
	 */
	pruneTileMemoryCache(params: PruneTileMemoryCacheParams): Promise<string>;
	/**
	 * Clear this layer's in-memory tile cache (bitmaps and GL resources).
	 * On-disk caches are untouched.
	 */
	clearTileMemoryCache(params: ClearTileMemoryCacheParams): Promise<string>;
	updateEnabledZoomMinMax(
		params: UpdateEnabledZoomMinMaxParams
	): Promise<string>;
	createBuildingLayer(params: CreateSubLayerParams): Promise<string>;
	removeBuildingLayer(params: RemoveLayerParams): Promise<string>;
	createLabelLayer(params: CreateSubLayerParams): Promise<string>;
	removeLabelLayer(params: RemoveLayerParams): Promise<string>;
	// Pure function of the theme file -- not tied to any particular map instance, so callers don't
	// need a nativeNodeHandle to ask "what styles does this theme offer". Cached natively by file
	// path + last-modified, and parses only the theme's <stylemenu> block rather than the whole
	// file (see RenderThemeMenuLoader.java).
	getRenderThemeOptions(
		params: GetRenderThemeOptionsParams
	): Promise<RenderStyleOption[]>;
	getMapFileInfo(params: GetMapFileInfoParams): Promise<MapFileInfo>;
}

export default TurboModuleRegistry.getEnforcing<Spec>('LayerMapsforge');
