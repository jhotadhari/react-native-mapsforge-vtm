/**
 * The layers that load something: a new file or setting counts also when the
 * last load failed or is still running, and inline callbacks change nothing.
 */

import {
	deferred,
	flushMicrotasks,
	renderHook,
	setContextValue,
} from '../../__fixtures__/reactHarness';
import LayerBitmapTile from '../LayerBitmapTile';
import LayerHillshading from '../LayerHillshading';
import LayerMapsforge from '../LayerMapsforge';
import LayerMBTilesBitmap from '../LayerMBTilesBitmap';

jest.mock('react', () => require('../../__fixtures__/reactHarness').reactMock);
jest.mock('react/jsx-runtime', () => ({
	jsx: () => null,
	jsxs: () => null,
	Fragment: 'Fragment',
}));

jest.mock('../../NativeModules/NativeLayerBitmapTile', () =>
	require('../../__fixtures__/nativeLayerModule').nativeLayerModule()
);
jest.mock('../../NativeModules/NativeLayerHillshading', () =>
	require('../../__fixtures__/nativeLayerModule').nativeLayerModule()
);
jest.mock('../../NativeModules/NativeLayerMapsforge', () =>
	require('../../__fixtures__/nativeLayerModule').nativeLayerModule()
);
jest.mock('../../NativeModules/NativeLayerMBTilesBitmap', () =>
	require('../../__fixtures__/nativeLayerModule').nativeLayerModule()
);
jest.mock('../../context/MapHandleContext', () => ({
	__esModule: true,
	default: {},
}));
jest.mock('../../compose/useLayerAnchor', () => ({
	__esModule: true,
	default: () => ({ uid: 'anchor', element: null }),
}));
jest.mock('../../compose/useSceneUuidBinding', () => ({
	__esModule: true,
	default: () => undefined,
}));
jest.mock('../ReindexScope', () => ({
	__esModule: true,
	default: () => null,
}));

const moduleOf = (path: string) => require(path).default;

const layers = [
	{
		name: 'LayerMapsforge',
		component: LayerMapsforge,
		module: '../../NativeModules/NativeLayerMapsforge',
		prop: 'mapFile',
		response: (uuid: string) => ({ uuid }),
	},
	{
		name: 'LayerMBTilesBitmap',
		component: LayerMBTilesBitmap,
		module: '../../NativeModules/NativeLayerMBTilesBitmap',
		prop: 'mapFile',
		response: (uuid: string) => ({ uuid }),
	},
	{
		name: 'LayerBitmapTile',
		component: LayerBitmapTile,
		module: '../../NativeModules/NativeLayerBitmapTile',
		prop: 'url',
		response: (uuid: string) => uuid,
	},
	{
		name: 'LayerHillshading',
		component: LayerHillshading,
		module: '../../NativeModules/NativeLayerHillshading',
		prop: 'hgtDirPath',
		response: (uuid: string) => uuid,
	},
];

describe.each(layers)('$name', ({ component, module, prop, response }) => {
	let creates: ReturnType<typeof deferred<any>>[];
	let native: any;

	beforeEach(() => {
		jest.spyOn(console, 'error').mockImplementation(() => {});
		setContextValue({ nativeNodeHandle: 7 });
		creates = [];
		native = moduleOf(module);
		native.createLayer.mockReset().mockImplementation(() => {
			const pending = deferred<any>();
			creates.push(pending);
			return pending.promise;
		});
		native.removeLayer
			.mockReset()
			.mockImplementation(({ uuid }: { uuid: string }) =>
				Promise.resolve(uuid)
			);
		native.updateEnabledZoomMinMax.mockClear();
	});

	afterEach(() => {
		jest.restoreAllMocks();
	});

	const mount = (props: Record<string, unknown>) => {
		const rendered = renderHook(
			component as unknown as (p: Record<string, unknown>) => unknown,
			props
		);
		return async (changed: Record<string, unknown>) => {
			rendered.rerender({ ...props, ...changed });
			Object.assign(props, changed);
			await flushMicrotasks();
		};
	};

	const settle = async (index: number, uuid?: string) => {
		if (uuid) {
			creates[index]!.resolve(response(uuid));
		} else {
			creates[index]!.reject({ userInfo: { errorMsg: 'no such file' } });
		}
		await flushMicrotasks();
	};

	const lastRequest = () => native.createLayer.mock.calls.at(-1)[0][prop];

	test('loads the right one after a wrong one', async () => {
		const onCreate = jest.fn();
		const update = mount({ [prop]: '/wrong', onCreate });
		await settle(0);
		await update({ [prop]: '/right' });
		expect(native.createLayer).toHaveBeenCalledTimes(2);
		expect(lastRequest()).toBe('/right');
		await settle(1, 'uuid-2');
		expect(onCreate).toHaveBeenCalledTimes(1);
	});

	test('changed while loading, the last one stays', async () => {
		const update = mount({ [prop]: '/a' });
		await update({ [prop]: '/b' });
		expect(lastRequest()).toBe('/b');
		await settle(0, 'uuid-a');
		await settle(1, 'uuid-b');
		expect(native.removeLayer.mock.calls.map(([p]: any) => p.uuid)).toEqual(
			['uuid-a']
		);
	});

	test('inline callbacks do not create or update again', async () => {
		const inline = () => ({
			onError: () => {},
			onChange: () => {},
			onCreate: () => {},
			onRemove: () => {},
		});
		const update = mount({ [prop]: '/a', ...inline() });
		await settle(0, 'uuid-a');
		await update(inline());
		await update(inline());
		expect(native.createLayer).toHaveBeenCalledTimes(1);
		expect(native.removeLayer).not.toHaveBeenCalled();
		expect(native.updateEnabledZoomMinMax).toHaveBeenCalledTimes(1);
	});

	test('calls the newest onCreate and onChange', async () => {
		const stale = jest.fn();
		const onCreate = jest.fn();
		const onChange = jest.fn();
		const update = mount({
			[prop]: '/a',
			onCreate: stale,
			onChange: stale,
		});
		await update({ onCreate, onChange });
		await settle(0, 'uuid-a');
		expect(onCreate).toHaveBeenCalledTimes(1);
		await update({ [prop]: '/b', onChange: stale });
		await update({ onChange });
		await settle(1, 'uuid-b');
		expect(onChange).toHaveBeenCalledTimes(1);
		expect(stale).not.toHaveBeenCalled();
	});

	const events = () => {
		const log: string[] = [];
		const handler = (name: string) => (e: { uuid: string }) => {
			log.push(`${name} ${e.uuid}`);
		};
		return {
			log,
			handlers: {
				onCreate: handler('create'),
				onChange: handler('change'),
				onRemove: handler('remove'),
			},
		};
	};

	test('tells nothing about a load that was replaced', async () => {
		const { log, handlers } = events();
		const update = mount({ [prop]: '/a', ...handlers });
		await update({ [prop]: '/b' });
		await settle(0, 'uuid-a');
		await settle(1, 'uuid-b');
		expect(log).toEqual(['create uuid-b']);
		await update({ [prop]: '/c' });
		await update({ [prop]: '/d' });
		await settle(2, 'uuid-c');
		await settle(3, 'uuid-d');
		expect(log).toEqual(['create uuid-b', 'change uuid-d']);
		expect(native.removeLayer).toHaveBeenCalledTimes(3);
	});

	test('fires onRemove once when unmounted during a replacement', async () => {
		const { log, handlers } = events();
		const rendered = renderHook(
			component as unknown as (p: Record<string, unknown>) => unknown,
			{ [prop]: '/a', ...handlers }
		);
		await flushMicrotasks();
		await settle(0, 'uuid-a');
		const removal = deferred<string>();
		native.removeLayer.mockImplementationOnce(() => removal.promise);
		rendered.rerender({ [prop]: '/b', ...handlers });
		await flushMicrotasks();
		rendered.unmount();
		removal.resolve('uuid-a');
		await flushMicrotasks();
		expect(log).toEqual(['create uuid-a', 'remove uuid-a']);
		expect(native.removeLayer).toHaveBeenCalledTimes(1);
		expect(native.createLayer).toHaveBeenCalledTimes(1);
	});
});
