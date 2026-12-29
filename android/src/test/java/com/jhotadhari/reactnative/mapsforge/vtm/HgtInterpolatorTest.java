package com.jhotadhari.reactnative.mapsforge.vtm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.Test;

public class HgtInterpolatorTest {

	private static HgtGrid grid( short nw, short ne, short sw, short se ) {
		HgtGrid grid = mock( HgtGrid.class );
		when( grid.size() ).thenReturn( 2 );
		when( grid.get( 0, 0 ) ).thenReturn( nw );
		when( grid.get( 0, 1 ) ).thenReturn( ne );
		when( grid.get( 1, 0 ) ).thenReturn( sw );
		when( grid.get( 1, 1 ) ).thenReturn( se );
		return grid;
	}

	@Test
	public void exactIsNotRounded() {
		HgtGrid grid = grid( (short) 10, (short) 11, (short) 10, (short) 11 );
		assertEquals( 10.25, HgtInterpolator.interpolateExact( grid, 42.5, 1.25 ), 1e-6 );
		assertEquals( 10, (short) HgtInterpolator.interpolate( grid, 42.5, 1.25 ) );
	}

	@Test
	public void noValueNextToAVoid() {
		HgtGrid grid = grid( (short) 10, (short) -32768, (short) 10, (short) 11 );
		assertTrue( Double.isNaN( HgtInterpolator.interpolateExact( grid, 42.5, 1.25 ) ) );
		assertNull( HgtInterpolator.interpolate( grid, 42.5, 1.25 ) );
	}
}
