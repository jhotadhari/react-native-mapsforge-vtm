/**
 * External dependencies
 */
import { useCallback, useRef } from 'react';

/**
 * A function with a stable identity that calls the latest `callback`. For
 * callback props, which are often written inline: as a dependency they don't
 * re-run effects, and what runs later doesn't call an outdated one.
 */
const useLatestCallback = <TArgs extends unknown[]>(
	callback?: null | ((...args: TArgs) => void)
) => {
	const callbackRef = useRef(callback);
	callbackRef.current = callback;
	return useCallback((...args: TArgs) => {
		callbackRef.current?.(...args);
	}, []);
};

export default useLatestCallback;
