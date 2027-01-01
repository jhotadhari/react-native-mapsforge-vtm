package com.jhotadhari.reactnative.mapsforge.vtm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.oscim.core.GeoPoint;
import org.oscim.core.MapPosition;
import org.oscim.core.MercatorProjection;
import org.oscim.core.Point;
import org.oscim.map.Ground;
import org.oscim.map.Viewport;

public class ScreenHitTest {

	private static final double DEGREES_PER_PIXEL = 0.001;

	/** Close to the equator, where a degree has the same size in all directions. */
	private static Viewport viewport( float bearing ) {
		return viewport( bearing, 1 );
	}

	/** @param squeeze how much smaller a degree of latitude is on the screen, as in a tilted map */
	private static Viewport viewport( float bearing, double squeeze ) {
		Viewport v = mock( Viewport.class );
		double a = Math.toRadians( bearing );
		doAnswer( i -> {
			( (MapPosition) i.getArgument( 0 ) ).setBearing( bearing );
			return true;
		} ).when( v ).getMapPosition( any( MapPosition.class ) );
		when( v.fromScreenPoint( anyFloat(), anyFloat() ) ).thenAnswer( i -> {
			double x = (float) i.getArgument( 0 ), y = (float) i.getArgument( 1 ) / squeeze;
			return new GeoPoint(
				-( x * Math.sin( a ) + y * Math.cos( a ) ) * DEGREES_PER_PIXEL,
				( x * Math.cos( a ) - y * Math.sin( a ) ) * DEGREES_PER_PIXEL );
		} );
		doAnswer( i -> {
			GeoPoint p = i.getArgument( 0 );
			Point out = i.getArgument( 2 );
			double east = p.getLongitude() / DEGREES_PER_PIXEL, south = -p.getLatitude() / DEGREES_PER_PIXEL;
			out.x = east * Math.cos( a ) + south * Math.sin( a );
			out.y = ( south * Math.cos( a ) - east * Math.sin( a ) ) * squeeze;
			return null;
		} ).when( v ).toScreenPoint( any( GeoPoint.class ), anyBoolean(), any( Point.class ) );
		return v;
	}

	@Test
	public void radiusIsTheSameOnATurnedMap() {
		for ( float bearing : new float[]{ 0, 45, 90, 180 } ) {
			assertEquals( 0.03, ScreenHit.toDegrees( viewport( bearing ), 100, 50, 30 ), 1e-4 );
		}
	}

	@Test
	public void turnedMapDecidesOnTheScreen() {
		Viewport v = viewport( 90 );
		GeoPoint near = v.fromScreenPoint( 100, 70 ), far = v.fromScreenPoint( 100, 90 );
		assertTrue( ScreenHit.isNear( v, near.getLongitude(), near.getLatitude(), 100, 50, 30 ) );
		assertFalse( ScreenHit.isNear( v, far.getLongitude(), far.getLatitude(), 100, 50, 30 ) );
	}

	@Test
	public void hiddenBehindAMountain() {
		Viewport v = viewport( 0 );
		when( v.getGround() ).thenReturn( mock( Ground.class ) );
		GeoPoint p = v.fromScreenPoint( 100, 50 );
		assertTrue( ScreenHit.isNear( v, p.getLongitude(), p.getLatitude(), 100, 50, 30 ) );
		when( v.isHidden( anyDouble(), anyDouble() ) ).thenReturn( true );
		assertFalse( ScreenHit.isNear( v, p.getLongitude(), p.getLatitude(), 100, 50, 30 ) );
	}

	private static Coordinate nearest( Viewport v, Geometry geometry, float x, float y, float distance ) {
		GeoPoint p = v.fromScreenPoint( x, y );
		return ScreenHit.nearest( v, geometry,
			new GeometryFactory().createPoint( new Coordinate( p.getLongitude(), p.getLatitude() ) ), x, y, distance );
	}

	private static Coordinate coordinate( Viewport v, float x, float y ) {
		GeoPoint p = v.fromScreenPoint( x, y );
		return new Coordinate( p.getLongitude(), p.getLatitude() );
	}

	@Test
	public void lineIsMeasuredOnTheScreen() {
		Viewport v = viewport( 30, 0.4 );
		// Diagonal on the screen, 28 pixels from the point. What is nearest in degrees is farther away.
		Geometry line = new GeometryFactory().createLineString( new Coordinate[]{
			coordinate( v, -100, -60 ), coordinate( v, 300, 340 ) } );
		Coordinate hit = nearest( v, line, 100, 100, 30 );
		assertNotNull( hit );
		Point screen = new Point();
		v.toScreenPoint( new GeoPoint( hit.y, hit.x ), false, screen );
		assertEquals( 80, screen.x, 1 );
		assertEquals( 120, screen.y, 1 );
		assertNull( nearest( v, line, 100, 100, 25 ) );
	}

	@Test
	public void partOfALineThatIsNotHidden() {
		Viewport v = viewport( 0 );
		when( v.getGround() ).thenReturn( mock( Ground.class ) );
		// Up and down again, 10 and 20 pixels from the point. The closer part is hidden.
		Geometry line = new GeometryFactory().createLineString( new Coordinate[]{
			coordinate( v, 110, -100 ), coordinate( v, 110, 200 ),
			coordinate( v, 120, 200 ), coordinate( v, 120, -100 ) } );
		double hiddenUntil = MercatorProjection.longitudeToX( 115 * DEGREES_PER_PIXEL );
		when( v.isHidden( anyDouble(), anyDouble() ) )
			.thenAnswer( i -> (double) i.getArgument( 0 ) < hiddenUntil );
		Coordinate hit = nearest( v, line, 100, 50, 30 );
		assertNotNull( hit );
		assertEquals( 120 * DEGREES_PER_PIXEL, hit.x, 1e-5 );
		assertNull( nearest( v, line, 100, 50, 15 ) );
	}

	@Test
	public void insideAShapeWithoutTolerance() {
		Viewport v = viewport( 30, 0.4 );
		Geometry shape = new GeometryFactory().createPolygon( new Coordinate[]{
			coordinate( v, 0, 0 ), coordinate( v, 200, 0 ), coordinate( v, 200, 200 ),
			coordinate( v, 0, 200 ), coordinate( v, 0, 0 ) } );
		assertNotNull( nearest( v, shape, 100, 100, 0 ) );
	}
}
