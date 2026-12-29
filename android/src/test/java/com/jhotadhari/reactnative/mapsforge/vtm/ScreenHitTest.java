package com.jhotadhari.reactnative.mapsforge.vtm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.Test;
import org.oscim.core.GeoPoint;
import org.oscim.core.MapPosition;
import org.oscim.core.Point;
import org.oscim.map.Ground;
import org.oscim.map.Viewport;

public class ScreenHitTest {

	private static final double DEGREES_PER_PIXEL = 0.001;

	/** Close to the equator, where a degree has the same size in all directions. */
	private static Viewport viewport( float bearing ) {
		Viewport v = mock( Viewport.class );
		double a = Math.toRadians( bearing );
		doAnswer( i -> {
			( (MapPosition) i.getArgument( 0 ) ).setBearing( bearing );
			return true;
		} ).when( v ).getMapPosition( any( MapPosition.class ) );
		when( v.fromScreenPoint( anyFloat(), anyFloat() ) ).thenAnswer( i -> {
			float x = i.getArgument( 0 ), y = i.getArgument( 1 );
			return new GeoPoint(
				-( x * Math.sin( a ) + y * Math.cos( a ) ) * DEGREES_PER_PIXEL,
				( x * Math.cos( a ) - y * Math.sin( a ) ) * DEGREES_PER_PIXEL );
		} );
		doAnswer( i -> {
			GeoPoint p = i.getArgument( 0 );
			Point out = i.getArgument( 2 );
			double east = p.getLongitude() / DEGREES_PER_PIXEL, south = -p.getLatitude() / DEGREES_PER_PIXEL;
			out.x = east * Math.cos( a ) + south * Math.sin( a );
			out.y = south * Math.cos( a ) - east * Math.sin( a );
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
}
