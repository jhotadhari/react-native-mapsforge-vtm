/**
 * Internal dependencies
 */
import { computeViewportBbox, latLngToMercator } from '../mercatorMath';

describe('computeViewportBbox', () => {
	const width = 400;
	const height = 840;
	const zoom = 14;
	const worldPx = 576 * Math.pow(2, zoom);

	/** Offsets from the center to west, south, east and north, in map widths. */
	const extent = (bearing: number, tilt: number) => {
		const bbox = computeViewportBbox(
			[
				8,
				49,
			],
			zoom,
			width,
			height,
			bearing,
			tilt,
			{ density: 1 }
		)!;
		const center = latLngToMercator(49, 8);
		const southWest = latLngToMercator(bbox[1], bbox[0]);
		const northEast = latLngToMercator(bbox[3], bbox[2]);
		const scale = worldPx / width;
		return {
			west: (center.mx - southWest.mx) * scale,
			south: (southWest.my - center.my) * scale,
			east: (northEast.mx - center.mx) * scale,
			north: (center.my - northEast.my) * scale,
		};
	};

	it('is the viewport when seen from above', () => {
		const { west, south, east, north } = extent(0, 0);
		expect(west).toBeCloseTo(0.5, 5);
		expect(east).toBeCloseTo(0.5, 5);
		expect(south).toBeCloseTo(1.05, 5);
		expect(north).toBeCloseTo(1.05, 5);
	});

	it('reaches farther to the top and is wider there when tilted', () => {
		const { west, south, east, north } = extent(0, 45);
		expect(north).toBeCloseTo((1.05 * 3) / (1.95 * Math.SQRT1_2), 5);
		expect(south).toBeCloseTo((1.05 * 3) / (4.05 * Math.SQRT1_2), 5);
		const farther = 1 + (north * Math.SQRT1_2) / 3;
		expect(west).toBeCloseTo(0.5 * farther, 5);
		expect(east).toBeCloseTo(0.5 * farther, 5);
	});

	it('ends where vtm stops drawing', () => {
		const { north } = extent(0, 65);
		expect(north).toBeCloseTo(5 / Math.sin((65 * Math.PI) / 180), 5);
	});

	it('turns with the map', () => {
		// The map content is turned clockwise by the bearing: up is west.
		const { west, east } = extent(90, 45);
		expect(west).toBeCloseTo(extent(0, 45).north, 5);
		expect(east).toBeCloseTo(extent(0, 45).south, 5);
	});
});
