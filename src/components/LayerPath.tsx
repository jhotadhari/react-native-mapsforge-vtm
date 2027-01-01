/**
 * External dependencies
 */
import { memo, useContext, useEffect, useMemo, useRef } from 'react';

/**
 * Internal dependencies
 */
import LayerPathModule, {
	type LayerPathProps,
	type LayerPathResponse,
	type PathTriggerParams,
} from '../NativeModules/NativeLayerPath';
import type { ErrorBase } from '../types';
import { splitPathCoordinates } from '../utils/screenPosition';
import useLayerPathEventSubscription from '../compose/useLayerPathEventSubscription';
import useLayerAnchor from '../compose/useLayerAnchor';
import useLayerEntry from '../compose/useLayerEntry';
import useSceneFragmentUuid from '../compose/useSceneFragmentUuid';
import useSceneFragmentReady from '../compose/useSceneFragmentReady';
import useSceneUuidBinding from '../compose/useSceneUuidBinding';
import useNativeLayerLifecycle from '../compose/useNativeLayerLifecycle';
import {
	enqueueCreatePath,
	enqueueRemovePath,
} from '../compose/PathBatchQueue';
import { enqueueUpdatePath } from '../compose/PathUpdateBatchQueue';
import { forgetContent, takeChanges, type SentPath } from '../compose/sentPath';
import reportNativeError from '../reportNativeError';
import MapHandleContext from '../context/MapHandleContext';
import SharedLayerContext from '../context/SharedLayerContext';
import { fragmentUuidFor, runUuidFor } from '../scene/ids';

const moduleDefaults = LayerPathModule.getConstants();

const LayerPathBase = ({
	coordinates,
	responseInclude: responseIncludeParams,
	gestureScreenDistance,
	paint,

	onCreate,
	onRemove,
	onChange,
	onError,

	onPress,
	onLongPress,
	onDoubleTap,
	onTrigger,
	triggerEvent,

	vtmSortIndex,
	order,
}: LayerPathProps & {
	/** Owner-injected sibling position inside a SharedLayer fragment. */
	vtmSortIndex?: number;
	/**
	 * Explicit position inside a fragment. Overrides vtmSortIndex — use it
	 * when the layer is nested inside wrapper components or host Views that
	 * can't forward the injected index. Lower = earlier = lower z-order.
	 */
	order?: number;
}) => {
	const { nativeNodeHandle, scene } = useContext(MapHandleContext);
	const sharedId = useContext(SharedLayerContext);
	const isGrouped = sharedId !== null;

	const responseInclude = useMemo(
		() => ({
			...moduleDefaults.responseInclude,
			...responseIncludeParams,
		}),
		[responseIncludeParams]
	);

	// Split the coordinates prop into the geographic coordinates and the
	// screen-anchored point descriptors. The string sugar ('50%', '100dp')
	// is normalized here — only numeric values cross the bridge.
	const { geoCoordinates, screenPoints } = useMemo(
		() => splitPathCoordinates(coordinates ?? []),
		[coordinates]
	);

	const paintJson = paint ? JSON.stringify(paint) : null;
	const responseIncludeJson = JSON.stringify(responseInclude);

	// onTrigger is different, it doesn't require native gesture detection.
	const supportsGestures = !!onPress || !!onLongPress || !!onDoubleTap;

	const hasCoordinates = geoCoordinates.length > 0 || screenPoints.length > 0;

	// Standalone: this component contributes an anchor and belongs to an
	// implicit type-run fragment. The fragment uuid is scene-authoritative
	// (keyed by the run's first member) — creating under it keeps the
	// collapse alive; self-keying would orphan members 2..N.
	const { uid: anchorUid, element: anchorElement } = useLayerAnchor({
		kind: 'layer',
		layerType: 'path',
		shared: true,
		active: !isGrouped,
	});

	const runFragmentUuid = useSceneFragmentUuid(isGrouped ? null : anchorUid);
	// Grouped entries wait until their owning fragment is in the committed plan
	// (owner anchor walked) so the atomic-add order hint is correct on mount.
	const ownerFragmentReady = useSceneFragmentReady(
		isGrouped ? sharedId : null,
		'path'
	);
	// The fragment uuid the current native entry was created under — ground
	// truth for detecting a run re-key (first member removed).
	const usedFragmentUuidRef = useRef<string | null>(null);

	// What the native entry got last, by its create or by an update.
	const sentRef = useRef<SentPath>({ uuid: null });

	const { uuid, triggerCreate, triggerRemove } = useNativeLayerLifecycle({
		// Standalone creation waits for the scene-resolved run key: without
		// it the entry would land under a self-keyed (unmanaged) fragment.
		enabled:
			!!nativeNodeHandle &&
			hasCoordinates &&
			(isGrouped ? ownerFragmentReady : runFragmentUuid !== null),
		create: ({ triggerOnCreate, triggerOnChange }) => {
			if (!nativeNodeHandle || !coordinates) {
				return Promise.reject<string>({
					userInfo: {
						errorMsg: 'Missing nativeNodeHandle or coordinates',
					},
				} as ErrorBase);
			}
			const fragmentUuid =
				sharedId !== null
					? fragmentUuidFor(sharedId, 'path')
					: // The scene-authoritative run key. Re-read from the live
						// plan at create time (a stale closure value can otherwise
						// self-key a non-first member); runUuidFor is the last-ditch
						// only for a first/single member whose run key isn't computed.
						(runFragmentUuid ??
						scene.plan().runKeysByAnchor.get(anchorUid) ??
						runUuidFor(anchorUid));
			usedFragmentUuidRef.current = fragmentUuid;
			// The absolute target order: the plan as if this entry were
			// already resolved — the fragment appears at its tree position.
			// The native side applies it atomically with the add.
			const layerUuids = scene
				.planWithResolved(isGrouped ? entryUid : anchorUid)
				.layers.map((l) => l.uuid);
			// Props that change while the create is in flight differ from this
			// and are sent once the uuid is known. Each create has its own
			// object, so one that was superseded can't claim the newer one.
			const sent: SentPath = {
				uuid: null,
				geoCoordinates,
				screenPoints,
				paintJson,
				responseIncludeJson,
				supportsGestures,
			};
			sentRef.current = sent;
			return enqueueCreatePath({
				nativeNodeHandle,
				fragmentUuid,
				layerUuids,
				supportsGestures,
				coordinates: geoCoordinates,
				// Always sent (possibly empty): the key itself carries the
				// "replace the anchor set" semantics on the native side.
				screenPoints,
				...(paint && { paint }),
				...(responseInclude && { responseInclude }),
				...(gestureScreenDistance && { gestureScreenDistance }),
			}).then((response: LayerPathResponse) => {
				sent.uuid = response.uuid;
				triggerOnCreate && onCreate ? onCreate(response) : null;
				triggerOnChange && onChange ? onChange(response) : null;
				return response.uuid;
			});
		},
		remove: (currentUuid, { triggerOnRemove }) => {
			if (!nativeNodeHandle) {
				return Promise.resolve(false);
			}
			return enqueueRemovePath(nativeNodeHandle, currentUuid)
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
	});

	// Grouped (inside a SharedLayer): declare an entry instead of an anchor.
	const entryUid = useLayerEntry({
		active: isGrouped,
		fragmentId: sharedId,
		layerType: 'path',
		sortIndex: order ?? vtmSortIndex,
		uuid,
	});

	// Standalone: bind the resolved entry uuid to the anchor uid — the
	// type-run fragment exists once one member resolved.
	useSceneUuidBinding(isGrouped ? null : anchorUid, uuid);

	// Standalone: when the type-run re-keys (its first member was removed),
	// the native entry must move to the new fragment — remove and recreate
	// under the new key. `uuid` is a dep so a re-key that lands while the
	// create is in-flight is caught when the stale uuid resolves.
	useEffect(() => {
		if (isGrouped || runFragmentUuid === null) {
			return;
		}
		if (usedFragmentUuidRef.current === runFragmentUuid) {
			return;
		}
		triggerRemove({ triggerOnRemove: false }).then((success) => {
			if (success) {
				triggerCreate({
					triggerOnCreate: false,
					triggerOnChange: true,
				});
			}
		});
	}, [
		isGrouped,
		runFragmentUuid,
		uuid,
		triggerRemove,
		triggerCreate,
	]);

	// Redraw the existing native layer in place when the line or its paint
	// changes, instead of tearing down and recreating the layer. Batched —
	// a bulk re-render (e.g. zoom re-simplification) collapses N per-entry
	// updates into one native updateLayers call.
	//
	// Only sent when something differs from what the entry got last, which
	// includes its create. `paint` is only included when it actually changed:
	// without it the native side keeps the style of the entry.
	useEffect(() => {
		if (!uuid || !nativeNodeHandle || !hasCoordinates) {
			return;
		}
		if (sentRef.current.uuid !== uuid) {
			sentRef.current = { uuid };
		}
		const sent = sentRef.current;
		const changes = takeChanges(sent, {
			geoCoordinates,
			screenPoints,
			paintJson,
			responseIncludeJson,
		});
		if (!changes) {
			return;
		}
		const update = enqueueUpdatePath({
			nativeNodeHandle,
			uuid,
			coordinates: geoCoordinates,
			// Always sent (possibly empty): the key itself carries the
			// "replace the anchor set" semantics on the native side.
			screenPoints,
			...(changes.paintChanged && paint && { paint }),
			...(responseInclude && { responseInclude }),
		});
		// The next run of this effect sends everything again.
		update.catch(() => forgetContent(sent));
		update
			.then((response: LayerPathResponse) => {
				onChange ? onChange(response) : null;
			})
			.catch((err: ErrorBase) => {
				reportNativeError(err, onError);
			});
	}, [
		uuid,
		nativeNodeHandle,
		hasCoordinates,
		geoCoordinates,
		screenPoints,
		paint,
		paintJson,
		responseInclude,
		responseIncludeJson,
		onChange,
		onError,
	]);

	// Update gesture detection on the existing native layer when the
	// handlers change, instead of tearing down and recreating the layer.
	// The create already carried the first value.
	useEffect(() => {
		if (!uuid || !nativeNodeHandle) {
			return;
		}
		const sent = sentRef.current;
		if (sent.uuid === uuid && sent.supportsGestures === supportsGestures) {
			return;
		}
		sent.supportsGestures = supportsGestures;
		LayerPathModule.updateSupportsGestures({
			nativeNodeHandle,
			uuid,
			supportsGestures,
		}).catch((err: ErrorBase) => {
			sent.supportsGestures = undefined;
			reportNativeError(err, onError);
		});
	}, [
		uuid,
		nativeNodeHandle,
		supportsGestures,
		onError,
	]);

	useEffect(() => {
		const remove = () => {
			if (triggerEvent) {
				triggerEvent.current = null;
			}
		};
		if (uuid) {
			if (triggerEvent) {
				triggerEvent.current = (params: PathTriggerParams) => {
					LayerPathModule.triggerEvent({
						...(nativeNodeHandle != null && { nativeNodeHandle }),
						uuid,
						...params,
					});
				};
			}
		} else {
			remove();
		}
		return remove;
	}, [
		uuid,
		nativeNodeHandle,
		triggerEvent,
	]);

	useLayerPathEventSubscription({
		uuid,
		onPress,
		onLongPress,
		onDoubleTap,
		onTrigger,
	});

	return anchorElement;
};

// Memoized: with thousands of paths, rendering all of them again because one
// came or went keeps the JS thread busy.
const LayerPath = Object.assign(memo(LayerPathBase), {
	displayName: 'LayerPath',
	defaults: moduleDefaults,
});

export default LayerPath;
