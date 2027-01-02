/**
 * External dependencies
 */
import { useContext, useEffect } from 'react';

/**
 * Internal dependencies
 */
import LayerMapsforgeModule, {
	BUILT_IN_THEMES,
	type LayerMapsforgeProps,
	type LayerMapsforgeResponse,
} from '../NativeModules/NativeLayerMapsforge';
import type { ErrorBase, ResponseBase } from '../types';
import useLayerAnchor from '../compose/useLayerAnchor';
import useSceneUuidBinding from '../compose/useSceneUuidBinding';
import useNativeLayerLifecycle from '../compose/useNativeLayerLifecycle';
import useLatestCallback from '../compose/useLatestCallback';
import reportNativeError from '../reportNativeError';
import MapHandleContext from '../context/MapHandleContext';
import ReindexScope from './ReindexScope';

/**
 * Buildings and labels each get their own real native layer (and uuid),
 * rendered as children of this component, rather than bundled into one
 * org.oscim.layers.GroupLayer (see AGENTS.md). Each renders its own anchor
 * (main, then buildings, then labels, in tree order) so the committed-tree
 * walk places them correctly regardless of when the sub-layers mount — they
 * are gated on the parent uuid and appear asynchronously.
 */
const LayerMapsforgeSubLayer = ({
	parentUuid,
	enabledZoomMin,
	enabledZoomMax,
	onError,
	createSubLayer,
	removeSubLayer,
}: {
	parentUuid: string;
	enabledZoomMin?: number;
	enabledZoomMax?: number;
	onError?: null | ((err: ErrorBase) => void);
	createSubLayer: (params: {
		nativeNodeHandle: number;
		parentUuid: string;
		enabledZoomMin?: number;
		enabledZoomMax?: number;
	}) => Promise<string>;
	removeSubLayer: (params: {
		nativeNodeHandle: number;
		uuid: string;
	}) => Promise<string>;
}) => {
	const { nativeNodeHandle } = useContext(MapHandleContext);

	const { uid: anchorUid, element: anchorElement } = useLayerAnchor({
		kind: 'layer',
	});

	const { uuid } = useNativeLayerLifecycle({
		enabled: !!nativeNodeHandle,
		create: () => {
			if (!nativeNodeHandle) {
				return Promise.reject<string>({
					userInfo: { errorMsg: 'Missing nativeNodeHandle' },
				} as ErrorBase);
			}
			return createSubLayer({
				nativeNodeHandle,
				parentUuid,
				...(enabledZoomMin !== undefined && {
					enabledZoomMin,
				}),
				...(enabledZoomMax !== undefined && {
					enabledZoomMax,
				}),
			});
		},
		remove: (currentUuid) => {
			if (!nativeNodeHandle) {
				return Promise.resolve(false);
			}
			return removeSubLayer({ nativeNodeHandle, uuid: currentUuid })
				.then(() => true)
				.catch((err: ErrorBase) => {
					reportNativeError(err, onError);
					return false;
				});
		},
		onError,
	});

	useSceneUuidBinding(anchorUid, uuid);

	useEffect(() => {
		if (nativeNodeHandle && uuid) {
			LayerMapsforgeModule.updateEnabledZoomMinMax({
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

const LayerMapsforge = ({
	mapFile,
	renderTheme,
	renderStyle,
	renderOverlays,
	hasBuildings = true,
	hasLabels = true,
	labelsOrder,
	enabledZoomMin,
	enabledZoomMax,
	onCreate: onCreateProp,
	onRemove: onRemoveProp,
	onChange: onChangeProp,
	onError: onErrorProp,
}: LayerMapsforgeProps) => {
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
	const renderOverlaysKey =
		renderOverlays && renderOverlays.length ? renderOverlays.join(',') : '';
	const recreateKey = JSON.stringify([
		mapFile,
		renderTheme,
		renderStyle,
		renderOverlaysKey,
	]);

	const { uuid } = useNativeLayerLifecycle({
		enabled: !!nativeNodeHandle && !!mapFile,
		create: ({ triggerOnCreate, triggerOnChange, isCurrent }) => {
			if (!nativeNodeHandle || !mapFile) {
				return Promise.reject<string>({
					userInfo: {
						errorMsg: 'Missing nativeNodeHandle or mapFile',
					},
				} as ErrorBase);
			}
			return LayerMapsforgeModule.createLayer({
				nativeNodeHandle,
				mapFile,
				...(renderTheme && { renderTheme }),
				...(renderStyle && { renderStyle }),
				...(renderOverlays && { renderOverlays }),
				hasBuildings: !!hasBuildings,
				hasLabels: !!hasLabels,
				...(enabledZoomMin !== undefined && {
					enabledZoomMin,
				}),
				...(enabledZoomMax !== undefined && {
					enabledZoomMax,
				}),
			}).then((response: LayerMapsforgeResponse) => {
				// Replaced meanwhile: the hook removes it, and nobody hears of it.
				if (isCurrent && !isCurrent()) {
					return response.uuid;
				}
				triggerOnCreate && onCreate ? onCreate(response) : null;
				triggerOnChange && onChange ? onChange(response) : null;
				return response.uuid;
			});
		},
		remove: (currentUuid, { triggerOnRemove, isUnmounted }) => {
			if (!nativeNodeHandle) {
				return Promise.resolve(false);
			}
			return LayerMapsforgeModule.removeLayer({
				nativeNodeHandle,
				uuid: currentUuid,
			})
				.then((removedUuid) => {
					(triggerOnRemove || isUnmounted?.()) && onRemove
						? onRemove({
								nativeNodeHandle,
								uuid: removedUuid,
							} as ResponseBase)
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

	// enabledZoomMin/enabledZoomMax changed -- update in place, same as every other layer type.
	useEffect(() => {
		if (nativeNodeHandle && uuid) {
			LayerMapsforgeModule.updateEnabledZoomMinMax({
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

	return (
		<>
			{anchorElement}
			{hasBuildings && uuid && (
				<LayerMapsforgeSubLayer
					parentUuid={uuid}
					enabledZoomMin={enabledZoomMin}
					enabledZoomMax={enabledZoomMax}
					onError={onError}
					createSubLayer={LayerMapsforgeModule.createBuildingLayer}
					removeSubLayer={LayerMapsforgeModule.removeBuildingLayer}
				/>
			)}
			{hasLabels && uuid && labelsOrder !== undefined && (
				<ReindexScope order={labelsOrder}>
					<LayerMapsforgeSubLayer
						parentUuid={uuid}
						enabledZoomMin={enabledZoomMin}
						enabledZoomMax={enabledZoomMax}
						onError={onError}
						createSubLayer={LayerMapsforgeModule.createLabelLayer}
						removeSubLayer={LayerMapsforgeModule.removeLabelLayer}
					/>
				</ReindexScope>
			)}
			{hasLabels && uuid && labelsOrder === undefined && (
				<LayerMapsforgeSubLayer
					parentUuid={uuid}
					enabledZoomMin={enabledZoomMin}
					enabledZoomMax={enabledZoomMax}
					onError={onError}
					createSubLayer={LayerMapsforgeModule.createLabelLayer}
					removeSubLayer={LayerMapsforgeModule.removeLabelLayer}
				/>
			)}
		</>
	);
};

LayerMapsforge.defaults = LayerMapsforgeModule.getConstants();
LayerMapsforge.BUILT_IN_THEMES = BUILT_IN_THEMES;

export default LayerMapsforge;
