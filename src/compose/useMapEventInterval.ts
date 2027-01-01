/**
 * External dependencies
 */
import { useEffect, useRef } from 'react';
import type { MapEventResponse } from '../NativeViews/MapsforgeVtmViewNativeComponent';

/**
 * Polls a map-event ref at a fixed interval, calling `callback` with the
 * latest {@link MapEventResponse} (or `null` if no event has arrived yet).
 *
 * Uses a callback-ref so the interval is NOT re-registered when the
 * callback identity changes — only an `intervalMs` change restarts the
 * timer.  This avoids churn when callbacks capture state that changes on
 * every render.
 *
 * The next tick is only scheduled once the callback is done. React Native
 * queues the ticks of a `setInterval` also while the JS thread is busy, so a
 * callback that takes longer than the interval would block it for good.
 *
 * @param eventRef    - A ref whose `.current` holds the most recent map
 *                      event.  Typically wired via
 *                      `<MapContainer onMapUpdate={…} />` or obtained
 *                      from a shared context.
 * @param intervalMs  - Poll interval in milliseconds.  Pass the same
 *                      value used for {@link MapContainerProps.mapUpdateInterval}.
 * @param callback    - Invoked on each tick with the latest event (or
 *                      `null`).  Stable across re-renders via callback-ref.
 */
export function useMapEventInterval(
	eventRef: React.MutableRefObject<MapEventResponse | null | undefined>,
	intervalMs: number,
	callback: (event: MapEventResponse | null) => void
): void {
	const callbackRef = useRef(callback);
	callbackRef.current = callback;

	useEffect(() => {
		let isActive = true;
		let id: ReturnType<typeof setTimeout>;
		const tick = () => {
			try {
				callbackRef.current(eventRef.current ?? null);
			} finally {
				if (isActive) {
					id = setTimeout(tick, intervalMs);
				}
			}
		};
		id = setTimeout(tick, intervalMs);
		return () => {
			isActive = false;
			clearTimeout(id);
		};
		// eventRef is a MutableRefObject — its identity is stable across
		// renders, so it doesn't need to be in the dependency array.
		// eslint-disable-next-line react-hooks/exhaustive-deps
	}, [intervalMs]);
}
