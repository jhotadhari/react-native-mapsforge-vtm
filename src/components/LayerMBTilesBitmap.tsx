/**
 * External dependencies
 */
import { useContext, useEffect } from 'react';

/**
 * Internal dependencies
 */
import LayerMBTilesBitmapModule, {
	type LayerMBTilesBitmapProps,
	type LayerMBTilesBitmapResponse,
} from '../NativeModules/NativeLayerMBTilesBitmap';
import type { ErrorBase } from '../types';
import useLayerAnchor from '../compose/useLayerAnchor';
import useSceneUuidBinding from '../compose/useSceneUuidBinding';
import useNativeLayerLifecycle from '../compose/useNativeLayerLifecycle';
import useLatestCallback from '../compose/useLatestCallback';
import reportNativeError from '../reportNativeError';
import MapHandleContext from '../context/MapHandleContext';

const LayerMBTilesBitmap = ({
	mapFile,
	transparentColor,
	alpha,
	enabledZoomMin,
	enabledZoomMax,
	cacheSize,
	cacheDirBase,
	cacheDirChild,
	onCreate: onCreateProp,
	onRemove: onRemoveProp,
	onChange: onChangeProp,
	onError: onErrorProp,
}: LayerMBTilesBitmapProps) => {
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
	const recreateKey = JSON.stringify([
		mapFile,
		transparentColor,
		cacheSize,
		cacheDirBase,
		cacheDirChild,
	]);

	const { uuid } = useNativeLayerLifecycle({
		enabled: !!nativeNodeHandle && !!mapFile,
		create: ({ triggerOnCreate, triggerOnChange }) => {
			if (!nativeNodeHandle || !mapFile) {
				return Promise.reject<string>({
					userInfo: {
						errorMsg: 'Missing nativeNodeHandle or mapFile',
					},
				} as ErrorBase);
			}
			return LayerMBTilesBitmapModule.createLayer({
				nativeNodeHandle,
				mapFile,
				...(transparentColor && { transparentColor }),
				...(alpha && { alpha }), // java side will ensure it is between 0 and 1.
				...(enabledZoomMin && {
					enabledZoomMin,
				}),
				...(enabledZoomMax && {
					enabledZoomMax,
				}),
				...(cacheSize !== undefined && {
					cacheSize: Math.round(cacheSize),
				}),
				...(cacheDirBase && { cacheDirBase: cacheDirBase.trim() }),
				...(cacheDirChild && { cacheDirChild: cacheDirChild.trim() }),
			}).then((response: LayerMBTilesBitmapResponse) => {
				triggerOnCreate && onCreate ? onCreate(response) : null;
				triggerOnChange && onChange ? onChange(response) : null;
				return response.uuid;
			});
		},
		remove: (currentUuid, { triggerOnRemove }) => {
			if (!nativeNodeHandle) {
				return Promise.resolve(false);
			}
			return LayerMBTilesBitmapModule.removeLayer({
				nativeNodeHandle,
				uuid: currentUuid,
			})
				.then((removedUuid) => {
					triggerOnRemove && onRemove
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
			LayerMBTilesBitmapModule.updateEnabledZoomMinMax({
				nativeNodeHandle,
				uuid,
				...(enabledZoomMin && {
					enabledZoomMin,
				}),
				...(enabledZoomMax && {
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

	useEffect(() => {
		if (nativeNodeHandle && uuid) {
			LayerMBTilesBitmapModule.setAlpha({
				nativeNodeHandle,
				uuid,
				...(alpha && { alpha }), // java side will ensure it is between 0 and 1.
			}).catch((err: ErrorBase) => {
				reportNativeError(err, onError);
			});
		}
	}, [
		alpha,
		nativeNodeHandle,
		uuid,
		onError,
	]);

	return anchorElement;
};

LayerMBTilesBitmap.defaults = LayerMBTilesBitmapModule.getConstants();

export default LayerMBTilesBitmap;
