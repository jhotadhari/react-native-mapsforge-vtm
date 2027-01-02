/**
 * Tests for useNativeLayerLifecycle's race handling: out-of-order create
 * resolutions must not clobber the tracked uuid (the zombie-entry bug), and
 * unmount must always clean up the newest native resource.
 *
 * The hook runs in the minimal React emulation of `__fixtures__/reactHarness`.
 */

import useNativeLayerLifecycle, {
	type CreateFlags,
	type RemoveFlags,
} from '../useNativeLayerLifecycle';

import {
	deferred,
	flushMicrotasks,
	renderHook,
} from '../../__fixtures__/reactHarness';

jest.mock('react', () => require('../../__fixtures__/reactHarness').reactMock);

type Lifecycle = {
	enabled: boolean;
	create: (flags: CreateFlags) => Promise<string>;
	remove: (uuid: string, flags: RemoveFlags) => Promise<boolean>;
	onError?: null | ((err: unknown) => void);
	recreateKey?: string;
};

const renderLifecycle = (
	lifecycle: Lifecycle,
	options?: { strictMode?: boolean }
) => {
	const rendered = renderHook(
		(props: Lifecycle) => useNativeLayerLifecycle(props),
		lifecycle,
		options
	);
	return {
		uuid: () => rendered.result().uuid,
		triggerCreate: (flags?: CreateFlags) =>
			rendered.result().triggerCreate(flags),
		triggerRemove: (flags?: RemoveFlags) =>
			rendered.result().triggerRemove(flags),
		result: rendered.result,
		rerender: rendered.rerender,
		unmount: rendered.unmount,
	};
};

// ── Tests ───────────────────────────────────────────────────────────────

describe('useNativeLayerLifecycle race handling', () => {
	test('a superseded create resolution self-removes instead of clobbering the tracked uuid', async () => {
		const removes: string[] = [];
		const first = deferred();
		const second = deferred();
		const create = jest
			.fn()
			.mockImplementationOnce(() => first.promise)
			.mockImplementationOnce(() => second.promise);
		const remove = jest.fn(async (uuid: string) => {
			removes.push(uuid);
			return true;
		});

		const rendered = renderLifecycle({ enabled: true, create, remove });
		await flushMicrotasks();
		expect(create).toHaveBeenCalledTimes(1);

		// A second create is issued while the first is still in-flight
		// (the re-key double-create pattern).
		rendered.triggerCreate({
			triggerOnCreate: false,
			triggerOnChange: true,
		});
		expect(create).toHaveBeenCalledTimes(2);

		// Newest resolves first.
		second.resolve('uuid-2');
		await flushMicrotasks();
		expect(rendered.uuid()).toBe('uuid-2');
		expect(remove).not.toHaveBeenCalled();

		// The stale (older) resolution lands afterwards — it must remove
		// its own resource, not overwrite the tracked uuid.
		first.resolve('uuid-1');
		await flushMicrotasks();
		expect(rendered.uuid()).toBe('uuid-2');
		expect(remove).toHaveBeenCalledWith('uuid-1', {
			triggerOnRemove: true,
		});

		// Unmount must remove the NEWEST uuid — proof the stale resolution
		// did not clobber the tracking.
		rendered.unmount();
		await flushMicrotasks();
		expect(removes).toEqual(['uuid-1', 'uuid-2']);
	});

	test('unmount during an in-flight create removes the created resource once it lands', async () => {
		const pending = deferred();
		const create = jest.fn(() => pending.promise);
		const remove = jest.fn(async () => true);

		const rendered = renderLifecycle({ enabled: true, create, remove });
		await flushMicrotasks();
		expect(create).toHaveBeenCalledTimes(1);

		rendered.unmount();
		pending.resolve('uuid-1');
		await flushMicrotasks();

		expect(remove).toHaveBeenCalledWith('uuid-1', {
			triggerOnRemove: true,
		});
		// State stays at the last committed value ('false' — the in-flight
		// marker) since the component is gone.
		expect(rendered.uuid()).toBe(false);
	});

	test('a plain create resolution is tracked without any removal', async () => {
		const pending = deferred();
		const create = jest.fn(() => pending.promise);
		const remove = jest.fn(async () => true);

		const rendered = renderLifecycle({ enabled: true, create, remove });
		await flushMicrotasks();
		pending.resolve('uuid-1');
		await flushMicrotasks();

		expect(rendered.uuid()).toBe('uuid-1');
		expect(remove).not.toHaveBeenCalled();
	});

	test('triggerRemove without a tracked uuid resolves false and never calls remove', async () => {
		const create = jest.fn(() => new Promise<string>(() => {}));
		const remove = jest.fn(async () => true);

		const rendered = renderLifecycle({ enabled: false, create, remove });
		await flushMicrotasks();
		expect(create).not.toHaveBeenCalled();

		const success = await rendered.triggerRemove();
		expect(success).toBe(false);
		expect(remove).not.toHaveBeenCalled();
	});

	test('triggerRemove removes the tracked uuid and clears it on success', async () => {
		const pending = deferred();
		const create = jest.fn(() => pending.promise);
		const remove = jest.fn(async () => true);

		const rendered = renderLifecycle({ enabled: true, create, remove });
		await flushMicrotasks();
		pending.resolve('uuid-1');
		await flushMicrotasks();

		const success = await rendered.triggerRemove();
		expect(success).toBe(true);
		expect(remove).toHaveBeenCalledWith('uuid-1', {
			triggerOnRemove: true,
		});
		expect(rendered.uuid()).toBeNull();

		// A second remove with nothing tracked is a no-op.
		const second = await rendered.triggerRemove();
		expect(second).toBe(false);
		expect(remove).toHaveBeenCalledTimes(1);
	});
});

/** Every create call stays open until the test settles it. */
const setup = (
	initial: Partial<Lifecycle> = {},
	options?: { strictMode?: boolean }
) => {
	const creates: ReturnType<typeof deferred<string>>[] = [];
	const create = jest.fn((_flags: CreateFlags) => {
		const pending = deferred<string>();
		creates.push(pending);
		return pending.promise;
	});
	const remove = jest.fn(async (_uuid: string, _flags: RemoveFlags) => true);
	let props: Lifecycle = {
		enabled: true,
		recreateKey: 'a',
		create,
		remove,
		...initial,
	};
	const rendered = renderLifecycle(props, options);
	return {
		...rendered,
		creates,
		create,
		remove,
		update: async (changed: Partial<Lifecycle>) => {
			props = { ...props, ...changed };
			rendered.rerender(props);
			await flushMicrotasks();
		},
		resolve: async (index: number, uuid: string) => {
			creates[index]!.resolve(uuid);
			await flushMicrotasks();
		},
		reject: async (index: number) => {
			creates[index]!.reject({ userInfo: { errorMsg: 'no such file' } });
			await flushMicrotasks();
		},
	};
};

const ON_CREATE = { triggerOnCreate: true, triggerOnChange: false };
const ON_CHANGE = { triggerOnCreate: false, triggerOnChange: true };

describe('useNativeLayerLifecycle recreateKey', () => {
	beforeEach(() => {
		jest.spyOn(console, 'error').mockImplementation(() => {});
	});
	afterEach(() => {
		jest.restoreAllMocks();
	});

	test('creates once with the same key', async () => {
		const t = setup();
		await flushMicrotasks();
		await t.resolve(0, 'uuid-1');
		await t.update({ create: jest.fn(t.create), remove: t.remove });
		expect(t.create).toHaveBeenCalledTimes(1);
		expect(t.remove).not.toHaveBeenCalled();
	});

	test('replaces the resource when the key changes', async () => {
		const t = setup();
		await t.resolve(0, 'uuid-1');
		await t.update({ recreateKey: 'b' });
		expect(t.remove).toHaveBeenCalledWith(
			'uuid-1',
			expect.objectContaining({ triggerOnRemove: false })
		);
		expect(t.create).toHaveBeenLastCalledWith(
			expect.objectContaining(ON_CHANGE)
		);
		await t.resolve(1, 'uuid-2');
		expect(t.uuid()).toBe('uuid-2');
	});

	test('a new key after a failed create creates again, as the first create', async () => {
		const t = setup();
		await t.reject(0);
		await t.update({ recreateKey: 'b' });
		expect(t.create).toHaveBeenCalledTimes(2);
		expect(t.create).toHaveBeenLastCalledWith(
			expect.objectContaining(ON_CREATE)
		);
		await t.resolve(1, 'uuid-2');
		expect(t.uuid()).toBe('uuid-2');
		expect(t.remove).not.toHaveBeenCalled();
	});

	test('the last key wins when it changes while loading', async () => {
		const t = setup();
		await t.update({ recreateKey: 'b' });
		await t.update({ recreateKey: 'c' });
		expect(t.create).toHaveBeenCalledTimes(3);
		await t.resolve(2, 'uuid-c');
		await t.resolve(0, 'uuid-a');
		await t.resolve(1, 'uuid-b');
		expect(t.uuid()).toBe('uuid-c');
		expect(t.remove.mock.calls.map(([uuid]) => uuid)).toEqual([
			'uuid-a',
			'uuid-b',
		]);
	});

	test('the last key wins when it changes while the old resource is removed', async () => {
		const removal = deferred<boolean>();
		const t = setup();
		await t.resolve(0, 'uuid-1');
		t.remove.mockImplementationOnce(() => removal.promise);
		await t.update({ recreateKey: 'b' });
		await t.update({ recreateKey: 'c' });
		removal.resolve(true);
		await flushMicrotasks();
		expect(t.create).toHaveBeenCalledTimes(2);
		await t.resolve(1, 'uuid-c');
		expect(t.uuid()).toBe('uuid-c');
		expect(t.remove).toHaveBeenCalledTimes(1);
	});

	test('a superseded change create does not fire onRemove', async () => {
		const t = setup();
		await t.resolve(0, 'uuid-1');
		await t.update({ recreateKey: 'b' });
		await t.update({ recreateKey: 'c' });
		await t.resolve(1, 'uuid-b');
		expect(t.remove).toHaveBeenLastCalledWith('uuid-b', {
			triggerOnRemove: false,
		});
	});

	test('a superseded failure is not passed to onError', async () => {
		const onError = jest.fn();
		const t = setup({ onError });
		await t.update({ recreateKey: 'b' });
		await t.reject(0);
		expect(onError).not.toHaveBeenCalled();
		await t.reject(1);
		expect(onError).toHaveBeenCalledTimes(1);
	});

	test('a failing create with an inline onError that sets state does not repeat', async () => {
		const t = setup();
		const inline = () => {
			const onError = jest.fn(() => {
				t.update({ onError: inline() });
			});
			return onError;
		};
		await t.update({ onError: inline() });
		await t.reject(0);
		await t.update({});
		expect(t.create).toHaveBeenCalledTimes(1);
		await t.update({ recreateKey: 'b' });
		await t.reject(1);
		await t.update({});
		expect(t.create).toHaveBeenCalledTimes(2);
	});

	test('calls the newest onError', async () => {
		const first = jest.fn();
		const second = jest.fn();
		const t = setup({ onError: first });
		await t.update({ onError: second });
		await t.reject(0);
		expect(first).not.toHaveBeenCalled();
		expect(second).toHaveBeenCalledTimes(1);
	});

	test('triggerCreate and triggerRemove keep their identity', async () => {
		const t = setup({ onError: () => {} });
		const { triggerCreate, triggerRemove } = t.result();
		await t.update({ onError: () => {} });
		expect(t.result().triggerCreate).toBe(triggerCreate);
		expect(t.result().triggerRemove).toBe(triggerRemove);
	});

	test('unmount while loading after a key change removes the late resource', async () => {
		const t = setup();
		await t.update({ recreateKey: 'b' });
		t.unmount();
		await t.resolve(0, 'uuid-a');
		await t.resolve(1, 'uuid-b');
		expect(t.remove.mock.calls.map(([uuid]) => uuid)).toEqual([
			'uuid-a',
			'uuid-b',
		]);
	});

	test('a key change that disables removes the resource, enabling creates again', async () => {
		const t = setup();
		await t.resolve(0, 'uuid-1');
		await t.update({ enabled: false, recreateKey: '' });
		expect(t.remove).toHaveBeenCalledTimes(1);
		expect(t.uuid()).toBeNull();
		await t.update({ enabled: true, recreateKey: 'b' });
		expect(t.create).toHaveBeenCalledTimes(2);
	});

	test('disabling while loading discards the late resource', async () => {
		const t = setup();
		await t.update({ enabled: false, recreateKey: '' });
		await t.resolve(0, 'uuid-a');
		expect(t.uuid()).toBeNull();
		expect(t.remove.mock.calls.map(([uuid]) => uuid)).toEqual(['uuid-a']);
		await t.update({ enabled: true, recreateKey: 'a' });
		expect(t.create).toHaveBeenCalledTimes(2);
	});

	test('StrictMode double effects leave one resource', async () => {
		const onError = jest.fn();
		const t = setup({ onError }, { strictMode: true });
		await flushMicrotasks();
		const count = t.creates.length;
		for (let i = 0; i < count - 1; i++) {
			await t.resolve(i, `uuid-${i}`);
		}
		await t.resolve(count - 1, 'uuid-last');
		expect(t.uuid()).toBe('uuid-last');
		expect(t.remove).toHaveBeenCalledTimes(count - 1);
		t.unmount();
		await flushMicrotasks();
		expect(t.remove).toHaveBeenCalledTimes(count);
	});

	const removedUuids = (t: ReturnType<typeof setup>) =>
		t.remove.mock.calls.map(([uuid]) => uuid);

	test('a create that asks isCurrent() is removed without onRemove', async () => {
		const t = setup();
		await t.update({ recreateKey: 'b' });
		expect(t.create.mock.calls[0]![0].isCurrent!()).toBe(false);
		expect(t.create.mock.calls[1]![0].isCurrent!()).toBe(true);
		await t.resolve(0, 'uuid-a');
		expect(t.remove).toHaveBeenLastCalledWith('uuid-a', {
			triggerOnRemove: false,
		});
	});

	test('a failed removal is tried again with the next key change', async () => {
		const t = setup();
		await t.resolve(0, 'uuid-1');
		t.remove.mockResolvedValueOnce(false);
		await t.update({ recreateKey: 'b' });
		expect(t.uuid()).toBe('uuid-1');
		expect(t.create).toHaveBeenCalledTimes(1);
		expect(t.remove).toHaveBeenCalledTimes(1);
		await t.update({ recreateKey: 'c' });
		expect(removedUuids(t)).toEqual(['uuid-1', 'uuid-1']);
		expect(t.create).toHaveBeenCalledTimes(2);
	});

	test('a removal that fails after another key change is not lost', async () => {
		const removal = deferred<boolean>();
		const t = setup();
		await t.resolve(0, 'uuid-1');
		t.remove.mockImplementationOnce(() => removal.promise);
		await t.update({ recreateKey: 'b' });
		await t.update({ recreateKey: 'c' });
		removal.resolve(false);
		await flushMicrotasks();
		await t.resolve(1, 'uuid-c');
		expect(t.uuid()).toBe('uuid-c');
		t.remove.mockResolvedValue(false);
		t.unmount();
		await flushMicrotasks();
		// Once more, and no more after that failed too.
		expect(removedUuids(t)).toEqual([
			'uuid-1',
			'uuid-c',
			'uuid-1',
		]);
	});

	test('a removal that fails after the unmount is tried once more', async () => {
		const removal = deferred<boolean>();
		const t = setup();
		await t.resolve(0, 'uuid-1');
		t.remove.mockImplementationOnce(() => removal.promise);
		t.remove.mockResolvedValue(false);
		await t.update({ recreateKey: 'b' });
		t.unmount();
		removal.resolve(false);
		await flushMicrotasks();
		expect(removedUuids(t)).toEqual(['uuid-1', 'uuid-1']);
		expect(t.create).toHaveBeenCalledTimes(1);
	});

	test('a create superseded by its own onCreate still gets onRemove', async () => {
		const t = setup();
		const create = jest.fn((flags: CreateFlags) =>
			t.create(flags).then((uuid) => {
				// onCreate that renders a new key right away, as with flushSync.
				if (flags.isCurrent!() && uuid === 'uuid-a') {
					t.update({ recreateKey: 'b' });
				}
				return uuid;
			})
		);
		await t.update({ create });
		await t.update({ recreateKey: 'a2' });
		await t.resolve(1, 'uuid-a');
		expect(t.remove).toHaveBeenLastCalledWith('uuid-a', {
			triggerOnRemove: true,
		});
	});
});
