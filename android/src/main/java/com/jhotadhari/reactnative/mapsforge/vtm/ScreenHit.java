package com.jhotadhari.reactnative.mapsforge.vtm;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.util.AffineTransformation;
import org.locationtech.jts.operation.distance.DistanceOp;
import org.oscim.core.GeoPoint;
import org.oscim.core.MapPosition;
import org.oscim.core.MercatorProjection;
import org.oscim.core.Point;
import org.oscim.map.Viewport;

/**
 * Hit tests of geometries by their distance on the screen.
 *
 * <p>Geometries are searched in degrees. As long as the map is seen from above
 * with north up, a distance on the screen can be converted to degrees. When it
 * is turned or tilted, on terrain and on the globe, that is only good enough to
 * find candidates, and {@link #nearest} decides.</p>
 */
public final class ScreenHit {

	/** Positions are rounded to a millionth of a degree, which can be a pixel when zoomed in. */
	private static final double ROUNDING_PX = 2;

	private ScreenHit() {}

	private static boolean isPlain( @NonNull Viewport viewport ) {
		MapPosition pos = new MapPosition();
		viewport.getMapPosition( pos );
		return viewport.getGround() == null && pos.getTilt() == 0 && pos.getBearing() == 0;
	}

	/**
	 * @return radius in degrees that contains everything within {@code distance} pixels of the
	 *         point on the screen
	 */
	public static float toDegrees( @NonNull Viewport viewport, float x, float y, float distance ) {
		GeoPoint center = viewport.fromScreenPoint( x, y );
		if ( isPlain( viewport ) ) {
			return (float) Math.abs( center.getLongitude()
				- viewport.fromScreenPoint( x + distance, y ).getLongitude() );
		}
		double max = 0;
		for ( int i = 0; i < 8; i++ ) {
			double angle = i * Math.PI / 4;
			GeoPoint p = viewport.fromScreenPoint(
				(float) ( x + distance * Math.cos( angle ) ),
				(float) ( y + distance * Math.sin( angle ) ) );
			double dLng = Math.abs( p.getLongitude() - center.getLongitude() );
			max = Math.max( max, Math.hypot(
				Math.min( dLng, 360 - dLng ),
				p.getLatitude() - center.getLatitude() ) );
		}
		return (float) max;
	}

	/**
	 * The point of a geometry that is closest to a point on the screen.
	 *
	 * @param geometry in degrees, not farther from {@code point} than {@link #toDegrees}
	 * @param point    where {@code x} and {@code y} are on the map, in degrees
	 * @return in degrees, null when it is farther away than {@code distance} pixels or hidden
	 */
	@Nullable
	public static Coordinate nearest(
		@NonNull Viewport viewport, @NonNull Geometry geometry,
		@NonNull org.locationtech.jts.geom.Point point, float x, float y, float distance
	) {
		Coordinate inDegrees = DistanceOp.nearestPoints( geometry, point )[0];
		if ( isPlain( viewport ) ) {
			return inDegrees;
		}
		// What is closest in degrees doesn't have to be closest on the screen.
		AffineTransformation toPixels = pixelsPerDegree( viewport, x, y, Math.max( distance, 10 ) );
		if ( toPixels != null ) {
			try {
				Coordinate onScreen = DistanceOp.nearestPoints(
					toPixels.transform( geometry ), toPixels.transform( point ) )[0];
				toPixels.getInverse().transform( onScreen, onScreen );
				if ( isNear( viewport, onScreen.x, onScreen.y, x, y, distance ) ) {
					return onScreen;
				}
			} catch ( org.locationtech.jts.geom.util.NoninvertibleTransformationException e ) {
				// Seen edge-on, inDegrees has to do.
			}
		}
		if ( isNear( viewport, inDegrees.x, inDegrees.y, x, y, distance ) ) {
			return inDegrees;
		}
		return geometry instanceof LineString && geometry.getNumPoints() > 2
			? nearestOfSegments( viewport, (LineString) geometry, point, x, y, distance )
			: null;
	}

	/**
	 * The closest point of a line can be hidden behind a mountain while another
	 * part of the line, also close, is not.
	 *
	 * @return on the first segment that is near and not hidden
	 */
	@Nullable
	private static Coordinate nearestOfSegments(
		@NonNull Viewport viewport, @NonNull LineString line,
		@NonNull org.locationtech.jts.geom.Point point, float x, float y, float distance
	) {
		float radius = toDegrees( viewport, x, y, distance );
		for ( int i = 1; i < line.getNumPoints(); i++ ) {
			LineString segment = line.getFactory().createLineString( new Coordinate[]{
				line.getCoordinateN( i - 1 ), line.getCoordinateN( i ) } );
			if ( segment.isWithinDistance( point, radius ) ) {
				Coordinate nearest = nearest( viewport, segment, point, x, y, distance );
				if ( nearest != null ) {
					return nearest;
				}
			}
		}
		return null;
	}

	/**
	 * How the map lies around a point on the screen, as if it was flat there.
	 */
	@Nullable
	private static AffineTransformation pixelsPerDegree(
		@NonNull Viewport viewport, float x, float y, float radius
	) {
		GeoPoint left = viewport.fromScreenPoint( x - radius, y );
		GeoPoint right = viewport.fromScreenPoint( x + radius, y );
		GeoPoint top = viewport.fromScreenPoint( x, y - radius );
		GeoPoint bottom = viewport.fromScreenPoint( x, y + radius );
		double size = 2 * radius;
		AffineTransformation toDegrees = new AffineTransformation(
			wrap( right.getLongitude() - left.getLongitude() ) / size,
			wrap( bottom.getLongitude() - top.getLongitude() ) / size, 0,
			( right.getLatitude() - left.getLatitude() ) / size,
			( bottom.getLatitude() - top.getLatitude() ) / size, 0 );
		try {
			return toDegrees.getInverse();
		} catch ( org.locationtech.jts.geom.util.NoninvertibleTransformationException e ) {
			return null;
		}
	}

	private static double wrap( double lng ) {
		return lng > 180 ? lng - 360 : lng < -180 ? lng + 360 : lng;
	}

	/**
	 * @return whether the position is within {@code distance} pixels of the point on the screen and
	 *         not hidden behind a mountain or the horizon
	 */
	public static boolean isNear(
		@NonNull Viewport viewport, double lng, double lat, float x, float y, float distance
	) {
		if ( isPlain( viewport ) ) {
			return true;
		}
		Point screen = new Point();
		viewport.toScreenPoint( new GeoPoint( lat, lng ), false, screen );
		return Math.hypot( screen.x - x, screen.y - y ) <= distance + ROUNDING_PX
			&& !isHidden( viewport, lng, lat );
	}

	public static boolean isHidden( @NonNull Viewport viewport, double lng, double lat ) {
		return viewport.getGround() != null && viewport.isHidden(
			MercatorProjection.longitudeToX( lng ), MercatorProjection.latitudeToY( lat ) );
	}
}
