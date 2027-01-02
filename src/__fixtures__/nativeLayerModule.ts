/** A mocked native layer module, as `jest.mock` factories return it. */
export const nativeLayerModule = () => ({
	__esModule: true,
	BUILT_IN_THEMES: [],
	default: {
		getConstants: () => ({}),
		createLayer: jest.fn(),
		removeLayer: jest.fn(),
		updateEnabledZoomMinMax: jest.fn(() => Promise.resolve()),
		setAlpha: jest.fn(() => Promise.resolve()),
	},
});
