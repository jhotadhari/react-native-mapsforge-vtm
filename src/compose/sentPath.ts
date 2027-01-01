/**
 * What a LayerPath sent to the native side last.
 *
 * With thousands of paths each unnecessary update counts: all coordinates
 * cross the bridge and the native side draws the line again. So LayerPath
 * remembers what the create or the last update carried, and only sends what
 * differs from it.
 */

import type { Position } from 'geojson';
import type { ScreenPosition } from '../utils/screenPosition';

/** `undefined` = the native side may have something else, so send it. */
export type SentPath = {
	/** The entry it was sent to, null while its create is in flight. */
	uuid: null | string;
	geoCoordinates?: readonly Position[];
	screenPoints?: readonly ScreenPosition[];
	/** null = no paint. */
	paintJson?: null | string;
	responseIncludeJson?: string;
	supportsGestures?: boolean;
};

export type PathContent = Required<
	Pick<
		SentPath,
		'geoCoordinates' | 'screenPoints' | 'paintJson' | 'responseIncludeJson'
	>
>;

const sameScreenPoints = (
	a: undefined | readonly ScreenPosition[],
	b: readonly ScreenPosition[]
): boolean =>
	a === b ||
	(a !== undefined &&
		a.length === b.length &&
		a.every((point, i) => {
			const other = b[i]!;
			return (
				point.index === other.index &&
				point.x === other.x &&
				point.y === other.y &&
				point.unit === other.unit
			);
		}));

/**
 * Compares the content of a path with what was sent last, and remembers it as
 * sent. Call {@link forgetContent} when sending fails.
 *
 * Any other coordinates array counts as changed. Comparing the numbers would
 * need a copy of them: the caller may have changed the sent ones in place.
 *
 * @return what has to be sent, null when nothing changed
 */
export const takeChanges = (
	sent: SentPath,
	content: PathContent
): null | { paintChanged: boolean } => {
	const paintChanged = sent.paintJson !== content.paintJson;
	const changed =
		paintChanged ||
		sent.responseIncludeJson !== content.responseIncludeJson ||
		sent.geoCoordinates !== content.geoCoordinates ||
		!sameScreenPoints(sent.screenPoints, content.screenPoints);
	Object.assign(sent, content);
	return changed ? { paintChanged } : null;
};

/** After a failed update it is unknown what the native side has. */
export const forgetContent = (sent: SentPath): void => {
	sent.geoCoordinates = undefined;
	sent.screenPoints = undefined;
	sent.paintJson = undefined;
	sent.responseIncludeJson = undefined;
};
