/**
 * Tests for what LayerPath sends to the native side after its create.
 *
 * React 19 has no react-test-renderer, so the component runs against a small
 * emulation of the hooks it uses (see useNativeLayerLifecycle.test.ts). The
 * hooks around it are mocked: the test decides when a create resolves.
 */

import type { LayerPathProps } from '../../NativeModules/NativeLayerPath';
import LayerPath from '../LayerPath';
import LayerPathModule from '../../NativeModules/NativeLayerPath';
import { enqueueCreatePath } from '../../compose/PathBatchQueue';
import { enqueueUpdatePath } from '../../compose/PathUpdateBatchQueue';

type Slot = { value?: unknown; deps?: unknown[]; cleanup?: unknown };

let mockSlots: Slot[] = [];
let mockCursor = 0;
let mockEffects: (() => void)[] = [];

const mockChanged = (slot: Slot, deps: unknown[]): boolean =>
	slot.deps === undefined ||
	slot.deps.some((dep, index) => !Object.is(dep, deps[index]));

const mockNextSlot = (): Slot => (mockSlots[mockCursor++] ??= {});

jest.mock('react', () => ({
	...jest.requireActual('react'),
	useContext: (context: { mockValue?: unknown }) => context.mockValue,
	useRef: (initial: unknown) => {
		const slot = mockNextSlot();
		slot.value ??= { current: initial };
		return slot.value;
	},
	useMemo: (create: () => unknown, deps: unknown[]) => {
		const slot = mockNextSlot();
		if (mockChanged(slot, deps)) {
			slot.value = create();
			slot.deps = deps;
		}
		return slot.value;
	},
	useEffect: (effect: () => unknown, deps: unknown[]) => {
		const slot = mockNextSlot();
		if (mockChanged(slot, deps)) {
			slot.deps = deps;
			mockEffects.push(() => {
				if (typeof slot.cleanup === 'function') {
					slot.cleanup();
				}
				slot.cleanup = effect();
			});
		}
	},
}));

jest.mock('../../NativeModules/NativeLayerPath', () => ({
	__esModule: true,
	default: {
		getConstants: () => ({
			responseInclude: { coordinates: 0, bounds: 0 },
		}),
		updateSupportsGestures: jest.fn(() => Promise.resolve({})),
	},
}));
jest.mock('../../context/MapHandleContext', () => ({
	__esModule: true,
	default: {
		mockValue: {
			nativeNodeHandle: 7,
			scene: {
				planWithResolved: () => ({ layers: [] }),
				plan: () => ({ runKeysByAnchor: new Map() }),
			},
		},
	},
}));
jest.mock('../../context/SharedLayerContext', () => ({
	__esModule: true,
	default: { mockValue: 'shared' },
}));
jest.mock('../../compose/useLayerAnchor', () => ({
	__esModule: true,
	default: () => ({ uid: 'anchor', element: null }),
}));
jest.mock('../../compose/useLayerEntry', () => ({
	__esModule: true,
	default: () => 'entry',
}));
jest.mock('../../compose/useSceneFragmentUuid', () => ({
	__esModule: true,
	default: () => null,
}));
jest.mock('../../compose/useSceneFragmentReady', () => ({
	__esModule: true,
	default: () => true,
}));
jest.mock('../../compose/useSceneUuidBinding', () => ({
	__esModule: true,
	default: () => undefined,
}));
jest.mock('../../compose/useLayerPathEventSubscription', () => ({
	__esModule: true,
	default: () => undefined,
}));
jest.mock('../../reportNativeError', () => ({
	__esModule: true,
	default: jest.fn(),
}));
jest.mock('../../compose/PathBatchQueue', () => ({
	enqueueCreatePath: jest.fn(),
	enqueueRemovePath: jest.fn(),
}));
jest.mock('../../compose/PathUpdateBatchQueue', () => ({
	enqueueUpdatePath: jest.fn(),
}));

type Create = (flags: {
	triggerOnCreate: boolean;
	triggerOnChange: boolean;
}) => Promise<string>;

let mockUuid: null | false | string = null;
let mockCreate: Create;

jest.mock('../../compose/useNativeLayerLifecycle', () => ({
	__esModule: true,
	default: ({ create }: { create: Create }) => {
		mockCreate = create;
		return {
			uuid: mockUuid,
			triggerCreate: jest.fn(),
			triggerRemove: jest.fn(),
		};
	},
}));

const createPath = enqueueCreatePath as jest.Mock;
const updatePath = enqueueUpdatePath as jest.Mock;
const updateSupportsGestures =
	LayerPathModule.updateSupportsGestures as jest.Mock;

const render = (props: LayerPathProps) => {
	mockCursor = 0;
	mockEffects = [];
	(LayerPath as unknown as { type: (p: LayerPathProps) => unknown }).type(
		props
	);
	mockEffects.forEach((effect) => effect());
};

const flush = async () => {
	for (let i = 0; i < 5; i++) {
		await Promise.resolve();
	}
};

/** Creates the entry with `props`, and renders `later` once it is there. */
const create = async (
	uuid: string,
	props: LayerPathProps,
	later: LayerPathProps = props
) => {
	createPath.mockResolvedValueOnce({ uuid, nativeNodeHandle: 7 });
	mockUuid = null;
	render(props);
	const created = mockCreate({
		triggerOnCreate: true,
		triggerOnChange: false,
	});
	mockUuid = false;
	render(later);
	await created;
	mockUuid = uuid;
	render(later);
	await flush();
};

const COORDINATES = [
	[13, 52],
	[14, 53],
];

const props = (changed: Partial<LayerPathProps> = {}): LayerPathProps => ({
	coordinates: COORDINATES,
	paint: { strokeWidth: 4 },
	...changed,
});

describe('LayerPath', () => {
	beforeEach(() => {
		jest.clearAllMocks();
		updatePath.mockImplementation(() =>
			Promise.resolve({ uuid: 'u1', nativeNodeHandle: 7 })
		);
		mockSlots = [];
	});

	test('is a memo component with defaults', () => {
		expect(LayerPath.defaults.responseInclude).toBeDefined();
		expect((LayerPath as unknown as { $$typeof: symbol }).$$typeof).toBe(
			Symbol.for('react.memo')
		);
	});

	test('sends nothing after the create', async () => {
		const onCreate = jest.fn();
		const onChange = jest.fn();
		await create('u1', props({ onCreate, onChange }));
		// With a new but equal paint, as from an inline one.
		render(props({ onCreate, onChange }));
		expect(createPath).toHaveBeenCalledTimes(1);
		expect(onCreate).toHaveBeenCalledTimes(1);
		expect(onChange).not.toHaveBeenCalled();
		expect(updatePath).not.toHaveBeenCalled();
		expect(updateSupportsGestures).not.toHaveBeenCalled();
	});

	test('sends what changed while the create was in flight', async () => {
		const onChange = jest.fn();
		const coordinates = [
			[13, 52],
			[15, 54],
		];
		await create(
			'u1',
			props(),
			props({ coordinates, onChange, onPress: jest.fn() })
		);
		expect(updatePath).toHaveBeenCalledTimes(1);
		expect(updatePath.mock.calls[0][0]).toMatchObject({
			uuid: 'u1',
			coordinates,
		});
		expect(updatePath.mock.calls[0][0]).not.toHaveProperty('paint');
		expect(onChange).toHaveBeenCalledTimes(1);
		expect(updateSupportsGestures).toHaveBeenCalledTimes(1);
		expect(updateSupportsGestures).toHaveBeenCalledWith({
			nativeNodeHandle: 7,
			uuid: 'u1',
			supportsGestures: true,
		});
	});

	test('sends the paint only when it changed', async () => {
		await create('u1', props());
		const paint = { strokeWidth: 5 };
		render(props({ paint }));
		expect(updatePath).toHaveBeenCalledTimes(1);
		expect(updatePath.mock.calls[0][0]).toMatchObject({ paint });
		render(
			props({
				paint,
				coordinates: [
					[1, 2],
					[3, 4],
				],
			})
		);
		expect(updatePath).toHaveBeenCalledTimes(2);
		expect(updatePath.mock.calls[1][0]).not.toHaveProperty('paint');
	});

	test('a failed update is sent again, with the paint', async () => {
		await create('u1', props());
		const changed = () => props({ paint: { strokeWidth: 5 } });
		updatePath.mockImplementationOnce(() => Promise.reject(new Error('x')));
		render(changed());
		await flush();
		render(changed());
		await flush();
		render(changed());
		expect(updatePath).toHaveBeenCalledTimes(2);
		expect(updatePath.mock.calls[1][0]).toMatchObject({
			paint: { strokeWidth: 5 },
		});
	});

	test('sends nothing after it was created again', async () => {
		await create('u1', props());
		await create('u2', props());
		expect(createPath).toHaveBeenCalledTimes(2);
		expect(updatePath).not.toHaveBeenCalled();
		render(
			props({
				coordinates: [
					[1, 2],
					[3, 4],
				],
			})
		);
		expect(updatePath).toHaveBeenCalledTimes(1);
		expect(updatePath.mock.calls[0][0]).toMatchObject({ uuid: 'u2' });
	});

	test('a create that was superseded does not count', async () => {
		// As in StrictMode: two creates, the first one resolves last.
		let resolveFirst!: (response: unknown) => void;
		createPath
			.mockReturnValueOnce(
				new Promise((resolve) => {
					resolveFirst = resolve;
				})
			)
			.mockResolvedValueOnce({ uuid: 'u2', nativeNodeHandle: 7 });
		const flags = { triggerOnCreate: false, triggerOnChange: false };
		mockUuid = null;
		render(props());
		const first = mockCreate(flags);
		const second = mockCreate(flags);
		await second;
		resolveFirst({ uuid: 'u1', nativeNodeHandle: 7 });
		await first;
		mockUuid = 'u2';
		render(props());
		expect(updatePath).not.toHaveBeenCalled();
		expect(updateSupportsGestures).not.toHaveBeenCalled();
	});
});
