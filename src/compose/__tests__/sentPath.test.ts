/**
 * Tests for what LayerPath sends again: only content that differs from what
 * was sent last.
 */

import type { Position } from 'geojson';
import {
	forgetContent,
	takeChanges,
	type PathContent,
	type SentPath,
} from '../sentPath';

const line = (): Position[] => [
	[13, 52],
	[
		14,
		53,
		100,
	],
];

const LINE = line();

const content = (changed: Partial<PathContent> = {}): PathContent => ({
	geoCoordinates: LINE,
	screenPoints: [],
	paintJson: '{"strokeWidth":4}',
	responseIncludeJson: '{}',
	...changed,
});

const sentWith = (sent: PathContent): SentPath => ({ uuid: 'u1', ...sent });

describe('takeChanges', () => {
	test('nothing changed', () => {
		expect(takeChanges(sentWith(content()), content())).toBeNull();
	});

	test.each<[string, Partial<PathContent>]>([
		[
			'the coordinates',
			{
				geoCoordinates: [
					[13, 52],
					[
						14,
						54,
						100,
					],
				],
			},
		],
		['a screen point', { screenPoints: [{ index: 0, x: 0.5, y: 0.5 }] }],
		['responseInclude', { responseIncludeJson: '{"bounds":2}' }],
	])('%s changed, but not the paint', (_name, changed) => {
		expect(takeChanges(sentWith(content()), content(changed))).toEqual({
			paintChanged: false,
		});
	});

	test('the paint changed or is gone', () => {
		for (const paintJson of ['{"strokeWidth":5}', null]) {
			expect(
				takeChanges(sentWith(content()), content({ paintJson }))
			).toEqual({ paintChanged: true });
		}
	});

	test('screen points are compared by their content', () => {
		const at = (x: number) =>
			content({ screenPoints: [{ index: 2, x, y: 0.5, unit: 'dp' }] });
		expect(takeChanges(sentWith(at(1)), at(1))).toBeNull();
		expect(takeChanges(sentWith(at(1)), at(2))).not.toBeNull();
	});

	test('a new array is sent after its positions were changed in place', () => {
		const geoCoordinates = line();
		const sent = sentWith(content({ geoCoordinates }));
		geoCoordinates[0]![0] = 10;
		const copy = geoCoordinates.map((position) => [...position]);
		expect(
			takeChanges(sent, content({ geoCoordinates: copy }))
		).not.toBeNull();
	});

	test('compares with what was sent last, not with the create', () => {
		const sent = sentWith(content());
		const longer = content({ geoCoordinates: [...line(), [15, 54]] });
		expect(takeChanges(sent, longer)).not.toBeNull();
		expect(takeChanges(sent, longer)).toBeNull();
		expect(takeChanges(sent, content())).not.toBeNull();
	});

	test('everything is sent when it is unknown what the entry has', () => {
		expect(takeChanges({ uuid: 'u1' }, content())).toEqual({
			paintChanged: true,
		});
		const sent = sentWith(content());
		forgetContent(sent);
		expect(takeChanges(sent, content())).toEqual({ paintChanged: true });
		expect(sent.uuid).toBe('u1');
	});
});
