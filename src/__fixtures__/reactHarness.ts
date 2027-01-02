/**
 * A minimal emulation of the React hooks, for tests without a renderer
 * (react-test-renderer is deprecated and not a dependency). Per-hook slots for useState/useRef/useCallback/
 * useEffect, renders scheduled by state changes, effect cleanups on unmount.
 *
 * Use it with `jest.mock('react', () => require(...).reactMock)`.
 */

type Slot = {
	value?: any;
	deps?: unknown[];
	effect?: () => void | (() => void);
	cleanup?: (() => void) | null;
	pending?: boolean;
};

type Instance = { slots: Slot[]; cursor: number; update: () => void };

let active: Instance | null = null;
let contextValue: unknown = null;

const depsChanged = (prev?: unknown[], next?: unknown[]): boolean =>
	!prev ||
	!next ||
	prev.length !== next.length ||
	prev.some((value, index) => !Object.is(value, next[index]));

const nextSlot = (): [Slot, Instance] => {
	const instance = active!;
	const index = instance.cursor++;
	instance.slots[index] ??= {};
	return [instance.slots[index]!, instance];
};

const useState = (initial: unknown) => {
	const [slot, instance] = nextSlot();
	if (!('value' in slot)) {
		const state = {
			current: initial,
			set: (next: unknown) => {
				if (!Object.is(state.current, next)) {
					state.current = next;
					instance.update();
				}
			},
		};
		slot.value = state;
	}
	return [slot.value.current, slot.value.set];
};

const useRef = (initial: unknown) => {
	const [slot] = nextSlot();
	slot.value ??= { current: initial };
	return slot.value;
};

const useCallback = (fn: unknown, deps: unknown[]) => {
	const [slot] = nextSlot();
	if (depsChanged(slot.deps, deps)) {
		slot.value = fn;
		slot.deps = deps;
	}
	return slot.value;
};

const useEffect = (effect: () => void | (() => void), deps?: unknown[]) => {
	const [slot] = nextSlot();
	if (depsChanged(slot.deps, deps)) {
		slot.effect = effect;
		slot.deps = deps;
		slot.pending = true;
	}
};

export const reactMock = {
	useState,
	useRef,
	useCallback,
	useEffect,
	useMemo: (fn: () => unknown) => fn(),
	useContext: () => contextValue,
};

/** What every `useContext` returns. */
export const setContextValue = (value: unknown) => {
	contextValue = value;
};

export const renderHook = <P, R>(
	hook: (props: P) => R,
	initialProps: P,
	{ strictMode = false }: { strictMode?: boolean } = {}
) => {
	let props = initialProps;
	let result!: R;
	let mounted = true;
	let scheduled = false;

	const instance: Instance = {
		slots: [],
		cursor: 0,
		update: () => {
			if (scheduled || !mounted) {
				return;
			}
			scheduled = true;
			Promise.resolve().then(() => {
				scheduled = false;
				if (mounted) {
					render();
				}
			});
		},
	};

	const cleanup = () => {
		instance.slots.forEach((slot) => {
			slot.cleanup?.();
			slot.cleanup = null;
		});
	};

	const runEffects = (all = false) => {
		instance.slots.forEach((slot) => {
			if (slot.effect && (all || slot.pending)) {
				slot.cleanup?.();
				slot.pending = false;
				slot.cleanup = slot.effect() ?? null;
			}
		});
	};

	const render = () => {
		instance.cursor = 0;
		active = instance;
		result = hook(props);
		runEffects();
	};

	render();
	if (strictMode) {
		// As React does it: unmount and mount the effects, without a render.
		cleanup();
		runEffects(true);
	}

	return {
		result: () => result,
		rerender: (nextProps: P = props) => {
			props = nextProps;
			render();
		},
		unmount: () => {
			mounted = false;
			cleanup();
		},
	};
};

export const flushMicrotasks = async (count = 20) => {
	for (let i = 0; i < count; i++) {
		await Promise.resolve();
	}
};

export const deferred = <T = string>() => {
	let resolve!: (value: T) => void;
	let reject!: (err: unknown) => void;
	const promise = new Promise<T>((res, rej) => {
		resolve = res;
		reject = rej;
	});
	return { promise, resolve, reject };
};
