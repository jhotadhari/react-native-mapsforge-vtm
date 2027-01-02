/**
 * External dependencies
 */
import { useContext, useEffect } from 'react';

/**
 * Internal dependencies
 */
import LayerBitmapTileModule, {
	type LayerBitmapTileProps,
} from '../NativeModules/NativeLayerBitmapTile';
import type { ErrorBase } from '../types';
import useLayerAnchor from '../compose/useLayerAnchor';
import useSceneUuidBinding from '../compose/useSceneUuidBinding';
import useNativeLayerLifecycle from '../compose/useNativeLayerLifecycle';
import useLatestCallback from '../compose/useLatestCallback';
import reportNativeError from '../reportNativeError';
import MapHandleContext from '../context/MapHandleContext';

const LayerBitmapTile = ({
	url,
	alpha,
	zoomMin,
	zoomMax,
	enabledZoomMin,
	enabledZoomMax,
	cacheSize,
	cacheDirBase,
	cacheDirChild,
	onCreate: onCreateProp,
	onRemove: onRemoveProp,
	onChange: onChangeProp,
	onError: onErrorProp,
}: LayerBitmapTileProps) => {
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
		url,
		zoomMin,
		zoomMax,
		cacheSize,
		cacheDirBase,
		cacheDirChild,
	]);

	const { uuid } = useNativeLayerLifecycle({
		enabled: !!nativeNodeHandle,
		create: ({ triggerOnCreate, triggerOnChange, isCurrent }) => {
			if (!nativeNodeHandle) {
				return Promise.reject<string>({
					userInfo: { errorMsg: 'Missing nativeNodeHandle' },
				} as ErrorBase);
			}
			return LayerBitmapTileModule.createLayer({
				nativeNodeHandle,
				...(url && { url }),
				...(alpha && { alpha }), // java side will ensure it is between 0 and 1.
				...(zoomMin && { zoomMin }),
				...(zoomMax && { zoomMax }),
				...(enabledZoomMin && {
					enabledZoomMin,
				}),
				...(enabledZoomMax && {
					enabledZoomMax,
				}),
				...(cacheSize && { cacheSize: Math.round(cacheSize) }),
				...(cacheDirBase && { cacheDirBase: cacheDirBase.trim() }),
				...(cacheDirChild && {
					cacheDirChild: cacheDirChild.trim(),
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
			return LayerBitmapTileModule.removeLayer({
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
			LayerBitmapTileModule.updateEnabledZoomMinMax({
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
			LayerBitmapTileModule.setAlpha({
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

LayerBitmapTile.defaults = LayerBitmapTileModule.getConstants();

export default LayerBitmapTile;
