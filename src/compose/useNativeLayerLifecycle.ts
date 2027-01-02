/**
 * External dependencies
 */
import { useCallback, useEffect, useRef, useState } from 'react';

/**
 * Internal dependencies
 */
import type { ErrorBase } from '../types';
import reportNativeError from '../reportNativeError';

export type CreateFlags = {
	triggerOnCreate: boolean;
	triggerOnChange: boolean;
	/**
	 * Passed to `create` by the hook: whether no newer create has replaced this one. Ask when the
	 * native call resolves, and skip the callbacks if not: the hook then removes the resource
	 * without onRemove. A `create` that never asks gets onRemove for it, as `triggerOnRemove`.
	 */
	isCurrent?: () => boolean;
};

export type RemoveFlags = {
	triggerOnRemove: boolean;
	/**
	 * Passed to `remove` when the hook replaces a resource, with `triggerOnRemove: false`. True when
	 * the component has unmounted meanwhile: fire onRemove then, nothing else will.
	 */
	isUnmounted?: () => boolean;
};

/**
 * Shared create/remove lifecycle for a native-side resource identified by a uuid (a map layer, or
 * an item like Marker living inside one). Owns the null -> false -> uuid state machine, creates on
 * mount and removes on unmount, and centralizes native error reporting -- callers only ever supply
 * how to actually create/remove the resource and how to turn the create response into whatever
 * shape their own onCreate/onChange/onRemove props expect.
 *
 * `enabled` gates whether `create` is even attempted (e.g. nativeNodeHandle being set, plus
 * whatever else a given resource additionally requires, like LayerPath needing non-empty
 * coordinates). Until a first attempt succeeds, uuid stays `null` whenever `enabled` is false, so
 * flipping `enabled` to true later (coordinates becoming non-empty, say) retries creation instead
 * of leaving uuid stuck.
 *
 * `recreateKey` is for what is baked into the native resource, like a file path: when it changes, the
 * resource is replaced, also when the last create failed or is still running. It is compared by value,
 * so a failing create is not repeated by rendering again.
 */
const useNativeLayerLifecycle = <TUuid extends string = string>({
	enabled,
	create,
	remove,
	onError,
	recreateKey,
}: {
	enabled: boolean;
	create: (flags: CreateFlags) => Promise<TUuid>;
	remove: (uuid: TUuid, flags: RemoveFlags) => Promise<boolean>;
	onError?: null | ((err: ErrorBase) => void);
	recreateKey?: string;
}) => {
	const [uuid, setUuid] = useState<null | false | TUuid>(null);

	// Always point at the latest closure/value, so triggerCreate/triggerRemove never need
	// `create`/`remove`/`uuid` themselves in their own deps. This matters for `uuid` in
	// particular: it's read here rather than closed over via deps so that triggerRemove's
	// identity stays stable across the null -> false -> uuid transitions, instead of changing on
	// every one of them -- callers with their own recreate effect depend on that identity to know
	// when to actually re-run, and a uuid-churned identity would make it fire on every creation,
	// not just on a real prop change.
	const createRef = useRef(create);
	createRef.current = create;
	const removeRef = useRef(remove);
	removeRef.current = remove;
	const uuidRef = useRef(uuid);
	uuidRef.current = uuid;
	// Mirror `enabled` so triggerCreate's guard always reflects the current
	// eligibility, matching the always-latest `createRef.current` it invokes.
	// Without this, a stale `enabled` captured in the closure can authorize a
	// create built in a different render (S11).
	const enabledRef = useRef(enabled);
	enabledRef.current = enabled;
	// A ref, so that an inline onError doesn't change the identity of the triggers.
	const onErrorRef = useRef(onError);
	onErrorRef.current = onError;
	const recreateKeyRef = useRef(recreateKey);
	recreateKeyRef.current = recreateKey;
	// The key of the latest create, null as long as there is none.
	const createdRef = useRef<null | { key?: string }>(null);
	// Whether a create has ever succeeded: a replacement is a change then.
	const succeededRef = useRef(false);
	// Replaced resources whose removal failed. Tried again with the next key change and at unmount.
	const leftoversRef = useRef(new Set<TUuid>());

	// Tracks whether the component is still mounted so in-flight create
	// resolutions can detect that the component unmounted before the
	// native resource was ready, and clean it up.
	const mountedRef = useRef(true);

	// Monotonic create generation. Every triggerCreate bumps it; a create
	// resolution whose generation is no longer current (a newer create was
	// issued while this one was in flight — e.g. a rapid re-key of the
	// owning type-run fragment) must NOT write uuidRef/setUuid. Without
	// this guard, out-of-order resolutions clobber the tracked uuid with a
	// stale one: the newest native resource becomes untracked, unmount
	// removes the stale uuid only, and the newest entry orphans as a
	// zombie. Stale resolutions instead remove the resource they just
	// created, so the native side never keeps an untracked duplicate.
	const createGenRef = useRef(0);

	const triggerCreate = useCallback(
		(
			flags: CreateFlags = {
				triggerOnCreate: true,
				triggerOnChange: false,
			}
		) => {
			if (!enabledRef.current) {
				return;
			}
			const gen = ++createGenRef.current;
			createdRef.current = { key: recreateKeyRef.current };
			uuidRef.current = false;
			setUuid(false);
			// What create() was told last: false, and it fired no callbacks.
			let toldCurrent: boolean | undefined;
			createRef
				.current({
					...flags,
					isCurrent: () => {
						toldCurrent = gen === createGenRef.current;
						return toldCurrent;
					},
				})
				.then((newUuid) => {
					if (gen !== createGenRef.current || !mountedRef.current) {
						// Superseded by a newer create cycle, or the
						// component unmounted while this create was
						// in-flight. Either way this native resource is
						// untracked — remove it so it can't orphan.
						// onRemove balances the onCreate that create()
						// fired, and tells an unmounted component's app.
						// A create that was told that it is superseded fired
						// nothing, so there is nothing to balance.
						removeRef
							.current(newUuid, {
								triggerOnRemove:
									gen === createGenRef.current ||
									(toldCurrent !== false &&
										(flags.triggerOnCreate ||
											!mountedRef.current)),
							})
							.catch((err: ErrorBase) => {
								reportNativeError(err, onErrorRef.current);
							});
						return;
					}
					// Update uuidRef IMMEDIATELY so the unmount
					// cleanup (which fires before React's re-render)
					// can see the real uuid and call removeLayer.
					// Without this, there is a race window where:
					// 1. Promise resolves → sees mountedRef true
					// 2. Component unmounts before React re-renders
					// 3. Unmount cleanup sees uuidRef=false → skips
					// 4. Native resource is orphaned (zombie).
					uuidRef.current = newUuid;
					succeededRef.current = true;
					setUuid(newUuid);
				})
				.catch((err: ErrorBase) => {
					// The error of a superseded create is about old props:
					// log it only.
					reportNativeError(
						err,
						gen === createGenRef.current ? onErrorRef.current : null
					);
				});
		},
		[]
	);

	const triggerRemove = useCallback(
		(flags: RemoveFlags = { triggerOnRemove: true }): Promise<boolean> => {
			const currentUuid = uuidRef.current;
			if (!currentUuid) {
				return Promise.resolve(false);
			}
			return new Promise<boolean>((resolve) => {
				removeRef
					.current(currentUuid, flags)
					.then((success) => {
						if (success) {
							setUuid(null);
						}
						resolve(success);
					})
					.catch((err: ErrorBase) => {
						reportNativeError(err, onErrorRef.current);
						resolve(false);
					});
			});
		},
		[]
	);

	// Removes a resource that is replaced. If that fails, it stays on the map: keep its uuid.
	const removeReplaced = useCallback(
		(oldUuid: TUuid, flags: RemoveFlags): Promise<boolean> =>
			removeRef
				.current(oldUuid, {
					...flags,
					isUnmounted: () => !mountedRef.current,
				})
				.catch((err: ErrorBase) => {
					reportNativeError(err, onErrorRef.current);
					return false;
				}),
		[]
	);

	// Once for each call, so a removal that keeps failing doesn't repeat endlessly.
	const removeLeftovers = useCallback(
		(flags: RemoveFlags) => {
			const leftovers = [...leftoversRef.current];
			leftoversRef.current.clear();
			leftovers.forEach((oldUuid) => {
				removeReplaced(oldUuid, flags).then((success) => {
					if (!success) {
						leftoversRef.current.add(oldUuid);
					}
				});
			});
		},
		[removeReplaced]
	);

	// Replaces the resource after recreateKey changed, whatever state it is in.
	const recreate = useCallback(() => {
		createdRef.current = { key: recreateKeyRef.current };
		removeLeftovers({ triggerOnRemove: false });
		// A create that is still running is outdated from now on.
		const gen = ++createGenRef.current;
		const flags = {
			triggerOnCreate: !succeededRef.current,
			triggerOnChange: succeededRef.current,
		};
		const createAgain = () => {
			if (enabledRef.current) {
				triggerCreate(flags);
			} else {
				createdRef.current = null;
				uuidRef.current = null;
				setUuid(null);
			}
		};
		const currentUuid = uuidRef.current;
		if (!currentUuid) {
			createAgain();
			return;
		}
		// Not tracked any more, so that nothing else removes it a second time.
		uuidRef.current = false;
		setUuid(false);
		removeReplaced(currentUuid, { triggerOnRemove: false }).then(
			(success) => {
				const isLatest = gen === createGenRef.current;
				if (success) {
					if (isLatest && mountedRef.current) {
						createAgain();
					}
				} else if (!mountedRef.current) {
					// The unmount is over, so this is the last chance.
					removeReplaced(currentUuid, { triggerOnRemove: true });
				} else if (isLatest) {
					// Tracked again: the next change or the unmount removes it.
					uuidRef.current = currentUuid;
					setUuid(currentUuid);
				} else {
					leftoversRef.current.add(currentUuid);
				}
			}
		);
	}, [
		triggerCreate,
		removeReplaced,
		removeLeftovers,
	]);

	// Create whenever we become eligible to. This effect legitimately needs to re-run on every
	// `uuid` transition (that's how it notices "nothing exists yet, and we can now create it"),
	// but it has no cleanup of its own -- removal is handled by the separate, mount/unmount-only
	// effect below.
	useEffect(() => {
		if (uuid === null && enabled) {
			triggerCreate({ triggerOnCreate: true, triggerOnChange: false });
		}
	}, [
		enabled,
		uuid,
		triggerCreate,
	]);

	// Declared after the effect above: a create it has just started already has
	// the current key.
	useEffect(() => {
		if (createdRef.current && createdRef.current.key !== recreateKey) {
			recreate();
		}
	}, [
		recreateKey,
		recreate,
	]);

	// Track mounted state so in-flight create resolutions can detect
	// that the component unmounted before the native resource was
	// ready. This MUST be separate from the unmount-remove effect
	// below: that effect needs a real uuid to enqueue a remove, but
	// this one runs unconditionally so triggerCreate can check
	// mountedRef.current regardless of uuid state.
	useEffect(() => {
		mountedRef.current = true;
		return () => {
			mountedRef.current = false;
		};
	}, []);

	// Remove on true unmount only. Deliberately *not* depending on `uuid`/`triggerRemove`'s
	// per-render identity: if this effect re-ran on every uuid transition like the one above, its
	// cleanup -- meant for unmount -- would fire on every transition too, and since
	// triggerRemoveRef.current always reads the *latest* uuid, it would end up removing a
	// just-created resource instead of only ever removing on a real unmount.
	const triggerRemoveRef = useRef(triggerRemove);
	triggerRemoveRef.current = triggerRemove;
	useEffect(() => {
		return () => {
			triggerRemoveRef.current({ triggerOnRemove: true });
			removeLeftovers({ triggerOnRemove: true });
		};
	}, [removeLeftovers]);

	return { uuid, triggerCreate, triggerRemove };
};

export default useNativeLayerLifecycle;
