package com.jhotadhari.reactnative.mapsforge.vtm.layer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GroundLineTest {

	private static final float[] VISIBLE = { 100, 200, -100, 200, -300, -400, 300, -400 };

	private static GroundLine line( float... points ) {
		GroundLine line = new GroundLine();
		line.points = points;
		line.count = points.length / 2;
		line.hidden = new boolean[line.count];
		line.starts = new boolean[line.count];
		line.starts[0] = true;
		return line;
	}

	@Test
	public void onlyTheVisiblePartOfALongLine() {
		double[] part = new double[2];
		assertTrue( GroundLine.clip( VISIBLE, 0, 0, 3000, 0, 0, part ) );
		assertArrayEquals( new double[]{ 0, 0.1 }, part, 1e-9 );
		assertTrue( GroundLine.clip( VISIBLE, 0, 1000, 0, -1000, 0, part ) );
		assertArrayEquals( new double[]{ 0.8, 1 }, part, 1e-9 );
	}

	@Test
	public void nothingOfALineBesideTheScreen() {
		double[] part = new double[2];
		assertFalse( GroundLine.clip( VISIBLE, 400, 0, 1000, 0, 0, part ) );
		assertFalse( GroundLine.clip( VISIBLE, 400, 0, 0, 100, 0, part ) );
		assertTrue( GroundLine.clip( VISIBLE, 400, 0, 0, 100, 200, part ) );
	}

	@Test
	public void keepsItsWidthInABend() {
		float[] strip = new float[12];
		line( 0, 0, 10, 0, 10, 10 ).getStrip( 1, strip );
		assertArrayEquals( new float[]{ 0, 1, 0, -1 }, java.util.Arrays.copyOfRange( strip, 0, 4 ), 1e-5f );
		assertArrayEquals( new float[]{ 9, 1, 11, -1 }, java.util.Arrays.copyOfRange( strip, 4, 8 ), 1e-5f );
		assertArrayEquals( new float[]{ 9, 10, 11, 10 }, java.util.Arrays.copyOfRange( strip, 8, 12 ), 1e-5f );
	}

	@Test
	public void turnsBackWithoutASpike() {
		float[] strip = new float[12];
		line( 0, 0, 10, 0, 0, 0 ).getStrip( 1, strip );
		for ( float value : strip ) {
			assertTrue( Math.abs( value ) <= 12 );
		}
	}

	@Test
	public void partsAreSeparate() {
		GroundLine line = line( 0, 0, 10, 0, 50, 50, 50, 60 );
		line.starts[2] = true;
		float[] strip = new float[16];
		line.getStrip( 1, strip );
		assertEquals( 10, strip[4], 1e-5f );
		assertEquals( 1, strip[5], 1e-5f );
		assertEquals( 49, strip[8], 1e-5f );
		assertEquals( 50, strip[9], 1e-5f );
	}
}
