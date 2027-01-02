/**
 * External dependencies
 */
import { useContext, useEffect } from 'react';

/**
 * Internal dependencies
 */
import LayerHillshadingModule, {
	type LayerHillshadingProps,
	type ShadingAlgorithm,
	type ShadingAlgorithmOptions,
} from '../NativeModules/NativeLayerHillshading';
import type { ErrorBase } from '../types';
import useLayerAnchor from '../compose/useLayerAnchor';
import useSceneUuidBinding from '../compose/useSceneUuidBinding';
import useNativeLayerLifecycle from '../compose/useNativeLayerLifecycle';
import useLatestCallback from '../compose/useLatestCallback';
import reportNativeError from '../reportNativeError';
import MapHandleContext from '../context/MapHandleContext';

export const shadingAlgorithms: { [value: string]: ShadingAlgorithm } = {
	CLASY_ADAPTIVE: 'AdaptiveClasyHillShading',
	CLASY_STANDARD: 'StandardClasyHillShading',
	CLASY_SIMPLE: 'SimpleClasyHillShading',
	CLASY_HALF_RES: 'HalfResClasyHillShading',
	CLASY_HI_RES: 'HiResClasyHillShading',
	SIMPLE: 'SimpleShadingAlgorithm',
	DIFFUSE_LIGHT: 'DiffuseLightShadingAlgorithm',
};

const clasyParamsKeys = [
	'maxSlope',
	'minSlope',
	'asymmetryFactor',
	'readingThreadsCount',
	'computingThreadsCount',
	'isPreprocess',
];

export const shadingAlgorithmsOptionKeys: { [value: string]: string[] } = {
	CLASY_ADAPTIVE: [
		...clasyParamsKeys,
		'isHqEnabled',
		'isHqEnabled1ArcSec',
		'qualityScale',
	],
	CLASY_STANDARD: clasyParamsKeys,
	CLASY_SIMPLE: clasyParamsKeys,
	CLASY_HALF_RES: clasyParamsKeys,
	CLASY_HI_RES: clasyParamsKeys,
	SIMPLE: ['linearity', 'scale'],
	DIFFUSE_LIGHT: ['heightAngle'],
};

export const shadingAlgorithmOptionsDefaults: ShadingAlgorithmOptions = {
	linearity: 0.1,
	scale: 0.666,
	heightAngle: 50,
	maxSlope: 80,
	minSlope: 0,
	asymmetryFactor: 0.5,
	readingThreadsCount: -1,
	computingThreadsCount: -1,
	isPreprocess: true,
	isHqEnabled: true,
	isHqEnabled1ArcSec: false,
	qualityScale: 1,
};

const LayerHillshading = ({
	hgtDirPath,
	zoomMin,
	zoomMax,
	enabledZoomMin,
	enabledZoomMax,
	shadingAlgorithm,
	shadingAlgorithmOptions,
	magnitude,
	cacheSize,
	cacheDirBase,
	cacheDirChild,
	recycleEvictedBitmaps,
	hgtMemoryCacheMaxMb,
	onCreate: onCreateProp,
	onRemove: onRemoveProp,
	onChange: onChangeProp,
	onError: onErrorProp,
}: LayerHillshadingProps) => {
	const { nativeNodeHandle } = useContext(MapHandleContext);
	const onCreate = useLatestCallback(onCreateProp);
	const onRemove = useLatestCallback(onRemoveProp);
	const onChange = useLatestCallback(onChangeProp);
	const onError = useLatestCallback(onErrorProp);

	const { uid: anchorUid, element: anchorElement } = useLayerAnchor({
		kind: 'layer',
	});

	// Baked in at construction, so a change needs a new native layer. By value:
	// see recreateKey of the hook.
	const shadingAlgorithmOptionsKey = JSON.stringify(shadingAlgorithmOptions);
	const recreateKey = JSON.stringify([
		hgtDirPath,
		zoomMin,
		zoomMax,
		shadingAlgorithm,
		magnitude,
		cacheSize,
		cacheDirBase,
		cacheDirChild,
		recycleEvictedBitmaps,
		hgtMemoryCacheMaxMb,
		shadingAlgorithmOptionsKey,
	]);

	const { uuid } = useNativeLayerLifecycle({
		enabled: !!nativeNodeHandle && !!hgtDirPath,
		create: ({ triggerOnCreate, triggerOnChange, isCurrent }) => {
			if (!nativeNodeHandle || !hgtDirPath) {
				return Promise.reject<string>({
					userInfo: {
						errorMsg: 'Missing nativeNodeHandle or hgtDirPath',
					},
				} as ErrorBase);
			}
			return LayerHillshadingModule.createLayer({
				nativeNodeHandle,
				hgtDirPath,
				...(zoomMin !== undefined && { zoomMin }),
				...(zoomMax !== undefined && { zoomMax }),
				...(enabledZoomMin !== undefined && {
					enabledZoomMin,
				}),
				...(enabledZoomMax !== undefined && {
					enabledZoomMax,
				}),
				...(shadingAlgorithm && { shadingAlgorithm }),
				...(shadingAlgorithmOptions && {
					shadingAlgorithmOptions: {
						...shadingAlgorithmOptionsDefaults,
						...shadingAlgorithmOptions,
					},
				}),
				...(magnitude !== undefined && {
					magnitude: Math.round(magnitude),
				}),
				...(cacheSize !== undefined && {
					cacheSize: Math.round(cacheSize),
				}),
				...(cacheDirBase && { cacheDirBase: cacheDirBase.trim() }),
				...(cacheDirChild && { cacheDirChild: cacheDirChild.trim() }),
				...(recycleEvictedBitmaps !== undefined && {
					recycleEvictedBitmaps,
				}),
				...(hgtMemoryCacheMaxMb !== undefined && {
					hgtMemoryCacheMaxMb,
				}),
			}).then((newUuid) => {
				// Replaced meanwhile: the hook removes it, and nobody hears of it.
				if (isCurrent && !isCurrent()) {
					return newUuid;
				}
				triggerOnCreate && onCreate
					? onCreate({ nativeNodeHandle, uuid: newUuid })
					: null;
				triggerOnChange && onChange
					? onChange({ nativeNodeHandle, uuid: newUuid })
					: null;
				return newUuid;
			});
		},
		remove: (currentUuid, { triggerOnRemove, isUnmounted }) => {
			if (!nativeNodeHandle) {
				return Promise.resolve(false);
			}
			return LayerHillshadingModule.removeLayer({
				nativeNodeHandle,
				uuid: currentUuid,
			})
				.then((removedUuid) => {
					(triggerOnRemove || isUnmounted?.()) && onRemove
						? onRemove({ nativeNodeHandle, uuid: removedUuid })
						: null;
					return true;
				})
				.catch((err: ErrorBase) => {
					reportNativeError(err, onError);
					return false;
				});
		},
		onError,
		recreateKey,
	});

	useSceneUuidBinding(anchorUid, uuid);

	// enabledZoomMin enabledZoomMax changed.
	useEffect(() => {
		if (nativeNodeHandle && uuid) {
			LayerHillshadingModule.updateEnabledZoomMinMax({
				nativeNodeHandle,
				uuid,
				...(enabledZoomMin !== undefined && {
					enabledZoomMin,
				}),
				...(enabledZoomMax !== undefined && {
					enabledZoomMax,
				}),
			}).catch((err: ErrorBase) => {
				reportNativeError(err, onError);
			});
		}
	}, [
		enabledZoomMin,
		enabledZoomMax,
		nativeNodeHandle,
		uuid,
		onError,
	]);

	return anchorElement;
};

LayerHillshading.defaults = LayerHillshadingModule.getConstants();
LayerHillshading.shadingAlgorithms = shadingAlgorithms;
LayerHillshading.shadingAlgorithmsOptionKeys = shadingAlgorithmsOptionKeys;
LayerHillshading.shadingAlgorithmOptionsDefaults =
	shadingAlgorithmOptionsDefaults;

export default LayerHillshading;
