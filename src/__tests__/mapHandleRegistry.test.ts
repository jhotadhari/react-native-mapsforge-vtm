import { createMapHandleRegistry } from '../compose/createMapHandle';

jest.mock('../NativeModules/NativeMapContainer', () => ({
	__esModule: true,
	default: {},
}));

describe('createMapHandleRegistry unwire', () => {
	it('keeps a newer handle when the old one is unwired late', () => {
		const registry = createMapHandleRegistry();
		registry.wire(1);
		registry.wire(2);
		const current = registry.getHandle();
		registry.unwire(1);
		expect(registry.getHandle()).toBe(current);
	});

	it('removes the matching handle', () => {
		const registry = createMapHandleRegistry();
		registry.wire(1);
		registry.unwire(1);
		expect(registry.getHandle()).toBeNull();
	});

	it('removes any handle without an argument', () => {
		const registry = createMapHandleRegistry();
		registry.wire(1);
		registry.unwire();
		expect(registry.getHandle()).toBeNull();
	});
});
