import MapContainer from './components/MapContainer';
import type {
	MapEventResponse,
	MapContainerProps,
	TapEventResponse,
	LongPressEventResponse,
	MapTapHit,
	GnssFilterNativeProps,
	GnssPosition,
} from './NativeViews/MapsforgeVtmViewNativeComponent';

import LayerMarker from './components/LayerMarker';
import Marker from './components/Marker';
import type {
	LayerMarkerProps,
	LayerMarkerTriggerEvent,
	MarkerEvent,
	MarkerProps,
	MarkerResponse,
	MarkerPaint,
	MarkerTriggerParams,
	ScreenPosition as MarkerScreenPosition,
} from './NativeModules/NativeLayerMarker';

import LayerLabel from './components/LayerLabel';
import type {
	LabelPaint,
	LabelPosition,
	LabelResponse,
	LayerLabelProps,
} from './NativeModules/NativeLayerLabel';

import LayerBitmapTile from './components/LayerBitmapTile';
import type { LayerBitmapTileProps } from './NativeModules/NativeLayerBitmapTile';

import LayerPath from './components/LayerPath';
import type {
	Bbox,
	PathPaint,
	LayerPathGestureResponse,
	LayerPathProps,
	LayerPathResponse,
	PathResponseInclude,
	PathTriggerEvent,
	PathTriggerParams,
	ScreenPosition as PathScreenPosition,
} from './NativeModules/NativeLayerPath';

import LayerPathJts from './components/LayerPathJts';
import type {
	PathJtsPaint,
	LayerPathJtsGestureResponse,
	LayerPathJtsProps,
	LayerPathJtsResponse,
	PathJtsResponseInclude,
	PathJtsTriggerEvent,
	PathJtsTriggerParams,
} from './NativeModules/NativeLayerPathJts';

import LayerScalebar from './components/LayerScalebar';
import type { LayerScalebarProps } from './NativeModules/NativeLayerScalebar';

import LayerScreenLine from './components/LayerScreenLine';
import type {
	LayerScreenLineProps,
	LineResponse,
	ScreenLinePaint,
	ScreenPosition as ScreenLineScreenPosition,
} from './NativeModules/NativeScreenLine';

import TerrainCursor from './components/TerrainCursor';
import type { TerrainCursorProps } from './components/TerrainCursor';

import LayerShape from './components/LayerShape';
import type {
	LayerShapeGestureResponse,
	LayerShapeProps,
	LayerShapeResponse,
	ShapeDefinition,
	ShapePaint,
	ShapeTriggerEvent,
	ShapeTriggerParams,
} from './NativeModules/NativeLayerShape';

import LayerMBTilesBitmap from './components/LayerMBTilesBitmap';
import type {
	LayerMBTilesBitmapResponse,
	LayerMBTilesBitmapProps,
} from './NativeModules/NativeLayerMBTilesBitmap';

import LayerHillshading from './components/LayerHillshading';
import type {
	ShadingAlgorithm,
	ShadingAlgorithmOptions,
	LayerHillshadingProps,
} from './NativeModules/NativeLayerHillshading';

import LayerMapsforge from './components/LayerMapsforge';
import type {
	RenderStyleOverlay,
	RenderStyleOption,
	LayerMapsforgeResponse,
	LayerMapsforgeProps,
	MapFileInfo,
} from './NativeModules/NativeLayerMapsforge';

import { getMapFileInfo } from './getMapFileInfo';
import useRenderStyleOptions from './compose/useRenderStyleOptions';
import useMap from './compose/useMap';
import type {
	EasingType,
	MapPositionTarget,
	AnimationOptions,
	FitBoundsOptions,
	GetPositionResponse,
	DebugLayerDump,
	FragmentSummaryEntry,
	RegistryDebugSnapshot,
	RegistryLayerEntry,
} from './compose/useMap';
import { enrichCoordinatesWithElevation } from './enrichCoordinates';
import {
	setNativeBufferPoolLimit,
	trimNativeBufferPool,
} from './nativeBufferPool';
import { setHillshadingMemoryDefaults } from './hillshadingMemory';
import type {
	ElevationAPI,
	EnrichCoordinatesOptions,
} from './enrichCoordinates';
import {
	clampLat,
	latLngToMercator,
	mercatorToLatLng,
	wrapLngDelta,
	wrapMxDelta,
	toScreenPosition as geoToScreenPosition,
	fromScreenPosition as screenToGeoPosition,
	computeViewportBbox,
	lngLatToTile,
	tileToBbox,
	snapBboxToTiles,
} from './mercatorMath';
import type { MercatorMathOptions, ViewportBbox } from './mercatorMath';
import CanvasAdapterModule from './NativeModules/NativeCanvasAdapter';
import GnssModule from './NativeModules/NativeGnssModule';
import type { ErrorWithErrorMsg } from './types';
import SharedLayer from './components/SharedLayer';
import ReindexScope from './components/ReindexScope';
import type { ReindexScopeProps } from './components/ReindexScope';
import { useLayerDebugInfo } from './debug/useLayerDebugInfo';
import type {
	LayerDebugEntry,
	LayerDebugInfo,
} from './debug/useLayerDebugInfo';
import LayerDebugTree from './debug/LayerDebugTree';
import type { LayerDebugTreeProps } from './debug/LayerDebugTree';

// Extension points — stable hooks/contexts that extension libraries
// (e.g. react-native-mapsforge-vtm-ext-grib) use to create custom layer types.
import MapHandleContext, {
	type MapHandleContextValue,
} from './context/MapHandleContext';
import useLayerAnchor from './compose/useLayerAnchor';
import type { UseLayerAnchorOptions } from './compose/useLayerAnchor';
import useLayerEntry from './compose/useLayerEntry';
import useSceneUuidBinding from './compose/useSceneUuidBinding';
import useSceneFragmentUuid from './compose/useSceneFragmentUuid';
import useSceneFragmentReady from './compose/useSceneFragmentReady';
import useSceneBusy from './compose/useSceneBusy';
import { LayerScene, setSceneMutationTrace } from './scene/LayerScene';
import { SceneSync } from './scene/SceneSync';
import { registerEntryPriorityHandler } from './scene/priorityHandlers';
import { fragmentUuidFor, runUuidFor } from './scene/ids';
import {
	createMapHandle,
	createMapHandleRegistry,
} from './compose/createMapHandle';
import type { MapHandleRegistry } from './compose/createMapHandle';
import { useMapEventInterval } from './compose/useMapEventInterval';
import { useViewportBbox } from './compose/useViewportBbox';
import useNativeLayerLifecycle, {
	type CreateFlags,
	type RemoveFlags,
} from './compose/useNativeLayerLifecycle';

import type {
	ScreenPosition,
	ScreenPositionUnit,
	ScreenPointObject,
	ScreenPointString,
	ScreenPointSugar,
	ScreenOrGeoPosition,
} from './utils/screenPosition';

export {
	// MapContainer and MapsforgeVtmViewNativeComponent.
	MapContainer,
	type MapEventResponse,
	type MapContainerProps,
	type TapEventResponse,
	type LongPressEventResponse,
	type MapTapHit,

	// LayerMarker, Marker and NativeLayerMarker.
	LayerMarker,
	Marker,
	type MarkerResponse,
	type LayerMarkerTriggerEvent,
	type MarkerEvent,
	type MarkerTriggerParams as TriggerParams,
	type MarkerPaint,
	type LayerMarkerProps,
	type MarkerProps,
	type MarkerScreenPosition,

	// LayerLabel and NativeLayerLabel.
	LayerLabel,
	type LabelPaint,
	type LabelPosition,
	type LabelResponse,
	type LayerLabelProps,

	// LayerBitmapTile and NativeLayerBitmapTile.
	LayerBitmapTile,
	type LayerBitmapTileProps,

	// LayerPath and NativeLayerPath.
	LayerPath,
	type PathResponseInclude,
	type PathPaint,
	type PathTriggerEvent,
	type PathTriggerParams,
	type Bbox,
	type LayerPathResponse,
	type LayerPathGestureResponse,
	type LayerPathProps,
	type PathScreenPosition,

	// LayerPathJts and NativeLayerPathJts.
	LayerPathJts,
	type PathJtsResponseInclude,
	type PathJtsPaint,
	type PathJtsTriggerEvent,
	type PathJtsTriggerParams,
	type LayerPathJtsResponse,
	type LayerPathJtsGestureResponse,
	type LayerPathJtsProps,

	// LayerScalebar and NativeLayerScalebar.
	LayerScalebar,
	type LayerScalebarProps,

	// LayerScreenLine and NativeScreenLine.
	LayerScreenLine,
	type ScreenLinePaint,
	type LineResponse,
	type LayerScreenLineProps,
	type ScreenLineScreenPosition,

	// TerrainCursor.
	TerrainCursor,
	type TerrainCursorProps,

	// LayerShape and NativeLayerShape.
	LayerShape,
	type ShapePaint,
	type ShapeDefinition,
	type ShapeTriggerEvent,
	type ShapeTriggerParams,
	type LayerShapeResponse,
	type LayerShapeGestureResponse,
	type LayerShapeProps,

	// LayerMBTilesBitmap and NativeLayerMBTilesBitmap.
	LayerMBTilesBitmap,
	type LayerMBTilesBitmapResponse,
	type LayerMBTilesBitmapProps,

	// LayerHillshading and NativeLayerHillshading.
	LayerHillshading,
	type ShadingAlgorithm,
	type ShadingAlgorithmOptions,
	type LayerHillshadingProps,

	// LayerMapsforge and NativeLayerMapsforge.
	LayerMapsforge,
	type RenderStyleOverlay,
	type RenderStyleOption,
	type LayerMapsforgeResponse,
	type LayerMapsforgeProps,

	// Header data of a .map file, without a layer.
	getMapFileInfo,
	type MapFileInfo,

	// useMap, createMapHandle, and MapHandleRegistry.
	useMap,
	createMapHandle,
	createMapHandleRegistry,
	type MapHandleRegistry,
	type EasingType,
	type MapPositionTarget,
	type AnimationOptions,
	type FitBoundsOptions,
	type GetPositionResponse,
	type DebugLayerDump,
	type FragmentSummaryEntry,
	type RegistryDebugSnapshot,
	type RegistryLayerEntry,

	// Native buffer pool (opt-in memory limit, process-wide).
	setNativeBufferPoolLimit,
	trimNativeBufferPool,

	// Hillshading HGT bitmap memory (opt-in defaults, process-wide).
	setHillshadingMemoryDefaults,

	// Elevation enrichment.
	enrichCoordinatesWithElevation,
	type ElevationAPI,
	type EnrichCoordinatesOptions,

	// Mercator / tile math (non-worklet — for worklet versions see
	// react-native-mapsforge-vtm/reanimated).
	clampLat,
	latLngToMercator,
	mercatorToLatLng,
	wrapLngDelta,
	wrapMxDelta,
	geoToScreenPosition,
	screenToGeoPosition,
	computeViewportBbox,
	lngLatToTile,
	tileToBbox,
	snapBboxToTiles,
	type MercatorMathOptions,
	type ViewportBbox,

	// GNSS track-recording filter types.
	type GnssFilterNativeProps,
	type GnssPosition,
	// Public convenience types re-exported from the native spec.
	// AltitudeSource is the string union accepted by GnssFilterOptions.altitude.source.
	// GnssFilterOptions is the user-facing config (matches GnssFilterNativeProps shape).

	// Other
	useRenderStyleOptions,
	CanvasAdapterModule,
	GnssModule,
	SharedLayer,
	ReindexScope,
	type ReindexScopeProps,
	type ErrorWithErrorMsg,

	// Debug tools
	useLayerDebugInfo,
	LayerDebugTree,
	type LayerDebugEntry,
	type LayerDebugInfo,
	type LayerDebugTreeProps,

	// Extension points for external layer-type libraries
	// (e.g. react-native-mapsforge-vtm-ext-grib).
	MapHandleContext,
	type MapHandleContextValue,
	useLayerAnchor,
	type UseLayerAnchorOptions,
	useLayerEntry,
	useSceneUuidBinding,
	useSceneFragmentUuid,
	useSceneFragmentReady,
	useSceneBusy,
	fragmentUuidFor,
	runUuidFor,
	LayerScene,
	setSceneMutationTrace,
	SceneSync,
	registerEntryPriorityHandler,
	useNativeLayerLifecycle,
	type CreateFlags,
	type RemoveFlags,
	useMapEventInterval,
	useViewportBbox,

	// Screen-anchored positions — the escape hatch that pins a point of a
	// native layer to the map's screen, re-resolved on the Java side per
	// frame. See docs/components/layer-path.md.
	type ScreenPosition,
	type ScreenPositionUnit,
	type ScreenPointString,
	type ScreenPointObject,
	type ScreenPointSugar,
	type ScreenOrGeoPosition,
};

// Shared path response type — union of both PathResponseInclude variants.
export type ResponseInclude = PathResponseInclude | PathJtsResponseInclude;

export type * from './types';
