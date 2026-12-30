package com.jhotadhari.reactnative.mapsforge.vtm.layer;

import androidx.annotation.Nullable;

import org.oscim.core.Point;
import org.oscim.core.Tile;
import org.oscim.map.Globe;
import org.oscim.map.Viewport;
import org.oscim.renderer.GLViewport;

/**
 * A line along the ground of the 3D map, as points on the screen: over
 * mountains and around the globe. Calculated anew for each frame that moves,
 * so it only follows the ground as closely as one can see.
 *
 * <p>All positions on the map are Mercator, 0 to 1. The screen has its origin
 * in the center, in pixels.</p>
 */
final class GroundLine {

	/** Of one segment. */
	static final int MAX_STEPS = 200;

	/** How much longer than wide a bend may be. */
	private static final float MAX_MITER = 2f;

	/** x and y of each point. */
	float[] points = new float[0];
	/** Whether a point is behind a mountain or the horizon. */
	boolean[] hidden = new boolean[0];
	/** Whether the line is interrupted before a point. */
	boolean[] starts = new boolean[0];
	int count;

	private final float[] matrix = new float[16];
	private final double[] part = new double[2];
	private final Point tmp = new Point();
	private boolean interrupted;

	void clear() {
		count = 0;
		interrupted = true;
	}

	/**
	 * Adds a segment, straight on the map.
	 *
	 * @param from       position on the map
	 * @param to         position on the map
	 * @param fromScreen where the first point is on the screen, if that is what is known
	 * @param toScreen   the same for the last point
	 * @param stepPx     distance of the points, in pixels of the map seen from above
	 */
	void add(
		GLViewport v,
		double[] from,
		double[] to,
		@Nullable float[] fromScreen,
		@Nullable float[] toScreen,
		float stepPx
	) {
		double size = v.pos.scale * Tile.SIZE;
		// Pixels relative to the center, on the shortest way around the world.
		double x = Globe.wrap(from[0] - v.pos.x) * size;
		double y = (from[1] - v.pos.y) * size;
		double dx = Globe.wrap(to[0] - from[0]) * size;
		double dy = (to[1] - from[1]) * size;

		Globe globe = v.getGlobe();
		part[0] = 0;
		part[1] = 1;
		if (globe == null && !clip(v.plane, x, y, dx, dy, stepPx, part)) {
			interrupted = true;
			return;
		}
		double length = Math.hypot(dx, dy) * (part[1] - part[0]);
		int steps = (int) Math.max(1, Math.min(MAX_STEPS, Math.ceil(length / stepPx)));
		reserve(count + steps + 1);
		v.viewproj.get(matrix);

		if (part[0] > 0) {
			interrupted = true;
		}
		// The first point is the last one of the segment before.
		int first = interrupted || count == 0 ? 0 : 1;
		for (int i = first; i <= steps; i++) {
			double t = part[0] + (part[1] - part[0]) * i / steps;
			float[] screen = t == 0 ? fromScreen : t == 1 ? toScreen : null;
			double px = x + t * dx, py = y + t * dy;
			if (screen != null) {
				append(screen[0], screen[1], false);
			} else if (globe != null) {
				double mapX = v.pos.x + px / size, mapY = v.pos.y + py / size;
				v.toScreenPoint(mapX, mapY, tmp);
				append((float) tmp.x, (float) tmp.y, v.isHidden(mapX, mapY));
			} else {
				addOnTerrain(v, px, py, size);
			}
		}
		if (part[1] < 1) {
			interrupted = true;
		}
	}

	private void addOnTerrain(GLViewport v, double px, double py, double size) {
		double mapX = v.pos.x + px / size, mapY = v.pos.y + py / size;
		float[] m = matrix;
		double pz = v.getGroundHeight(mapX, mapY);
		double w = m[3] * px + m[7] * py + m[11] * pz + m[15];
		// Behind the viewer it would appear on the opposite side of the screen.
		if (w < Viewport.VIEW_NEAR) {
			interrupted = true;
			return;
		}
		double sx = (m[0] * px + m[4] * py + m[8] * pz + m[12]) / w;
		double sy = (m[1] * px + m[5] * py + m[9] * pz + m[13]) / w;
		append(
			(float) (sx * v.getWidth() / 2),
			(float) (-sy * v.getHeight() / 2),
			v.isHidden(mapX, mapY)
		);
	}

	private void append(float x, float y, boolean isHidden) {
		points[count * 2] = x;
		points[count * 2 + 1] = y;
		hidden[count] = isHidden;
		starts[count] = interrupted;
		interrupted = false;
		count++;
	}

	private void reserve(int size) {
		if (hidden.length < size) {
			points = java.util.Arrays.copyOf(points, size * 2);
			hidden = java.util.Arrays.copyOf(hidden, size);
			starts = java.util.Arrays.copyOf(starts, size);
		}
	}

	/**
	 * Limits a line to the box around what is visible of the map.
	 *
	 * @param corners of the visible part, x and y
	 * @param part    set to the visible part of the line, 0 to 1
	 * @return false when nothing is visible
	 */
	static boolean clip(
		float[] corners, double x, double y, double dx, double dy, double margin, double[] part
	) {
		double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
		double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
		for (int i = 0; i < 8; i += 2) {
			minX = Math.min(minX, corners[i]);
			maxX = Math.max(maxX, corners[i]);
			minY = Math.min(minY, corners[i + 1]);
			maxY = Math.max(maxY, corners[i + 1]);
		}
		double t0 = 0, t1 = 1;
		for (int i = 0; i < 4; i++) {
			double direction = i == 0 ? -dx : i == 1 ? dx : i == 2 ? -dy : dy;
			double space = margin
				+ (i == 0 ? x - minX : i == 1 ? maxX - x : i == 2 ? y - minY : maxY - y);
			if (direction == 0) {
				if (space < 0) {
					return false;
				}
			} else if (direction < 0) {
				t0 = Math.max(t0, space / direction);
			} else {
				t1 = Math.min(t1, space / direction);
			}
		}
		part[0] = t0;
		part[1] = t1;
		return t0 < t1;
	}

	/**
	 * The two borders of the line, for one triangle strip per part.
	 *
	 * @param out 4 values per point
	 */
	void getStrip(float halfWidth, float[] out) {
		for (int i = 0; i < count; i++) {
			boolean hasPrev = !starts[i];
			boolean hasNext = i + 1 < count && !starts[i + 1];
			float ax = 0, ay = 0, bx = 0, by = 0;
			if (hasPrev) {
				float dx = points[i * 2] - points[i * 2 - 2];
				float dy = points[i * 2 + 1] - points[i * 2 - 1];
				float len = (float) Math.hypot(dx, dy);
				if (len > 0) {
					ax = dx / len;
					ay = dy / len;
				}
			}
			if (hasNext) {
				float dx = points[i * 2 + 2] - points[i * 2];
				float dy = points[i * 2 + 3] - points[i * 2 + 1];
				float len = (float) Math.hypot(dx, dy);
				if (len > 0) {
					bx = dx / len;
					by = dy / len;
				}
			}
			float x = ax + bx, y = ay + by;
			float len = (float) Math.hypot(x, y);
			if (len < 1e-3f) {
				// It turns back.
				x = ax;
				y = ay;
				len = (float) Math.hypot(x, y);
			}
			float nx = 0, ny = 0;
			if (len > 0) {
				nx = -y / len;
				ny = x / len;
				// Wider in bends, so that the line itself keeps its width.
				float cos = hasNext ? nx * -by + ny * bx : 1;
				float width = halfWidth * Math.min(MAX_MITER, cos > 0 ? 1 / cos : 1);
				nx *= width;
				ny *= width;
			}
			out[i * 4] = points[i * 2] + nx;
			out[i * 4 + 1] = points[i * 2 + 1] + ny;
			out[i * 4 + 2] = points[i * 2] - nx;
			out[i * 4 + 3] = points[i * 2 + 1] - ny;
		}
	}

	/** Whether the line from a point to the next one is hidden. */
	boolean isHiddenAfter(int i) {
		return hidden[i] && hidden[i + 1];
	}
}
