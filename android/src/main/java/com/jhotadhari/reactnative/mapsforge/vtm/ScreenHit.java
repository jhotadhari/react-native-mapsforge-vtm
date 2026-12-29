package com.jhotadhari.reactnative.mapsforge.vtm;

import androidx.annotation.NonNull;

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
 * find candidates, and {@link #isNear} decides.</p>
 */
public final class ScreenHit {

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
		return Math.hypot( screen.x - x, screen.y - y ) <= distance && !isHidden( viewport, lng, lat );
	}

	public static boolean isHidden( @NonNull Viewport viewport, double lng, double lat ) {
		return viewport.getGround() != null && viewport.isHidden(
			MercatorProjection.longitudeToX( lng ), MercatorProjection.latitudeToY( lat ) );
	}
}
