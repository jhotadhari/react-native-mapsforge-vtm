/**
 * Tests for the timer of useMapEventInterval. React is replaced by the two
 * hooks it uses: the effect runs at once and its cleanup is kept.
 */

import { useMapEventInterval } from '../useMapEventInterval';

let mockCleanup: undefined | (() => void);

jest.mock('react', () => ({
	useRef: (current: unknown) => ({ current }),
	useEffect: (effect: () => () => void) => {
		mockCleanup = effect();
	},
}));

const eventRef = { current: null };

describe('useMapEventInterval', () => {
	beforeEach(() => jest.useFakeTimers());
	afterEach(() => jest.useRealTimers());

	test('calls back at the interval until it is unmounted', () => {
		const callback = jest.fn();
		useMapEventInterval(eventRef, 40, callback);
		expect(callback).not.toHaveBeenCalled();
		jest.advanceTimersByTime(120);
		expect(callback).toHaveBeenCalledTimes(3);
		mockCleanup!();
		jest.advanceTimersByTime(120);
		expect(callback).toHaveBeenCalledTimes(3);
	});

	test('has no tick waiting while the callback runs', () => {
		const waiting: number[] = [];
		useMapEventInterval(eventRef, 40, () => {
			waiting.push(jest.getTimerCount());
		});
		jest.advanceTimersByTime(80);
		expect(waiting).toEqual([0, 0]);
	});

	test('goes on after an error, but not after an unmount in the callback', () => {
		const callback = jest.fn(() => {
			throw new Error('x');
		});
		useMapEventInterval(eventRef, 40, callback);
		expect(() => jest.advanceTimersByTime(40)).toThrow('x');
		expect(jest.getTimerCount()).toBe(1);
		callback.mockImplementation(() => mockCleanup!() as never);
		jest.advanceTimersByTime(40);
		expect(jest.getTimerCount()).toBe(0);
	});
});
