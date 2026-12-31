package com.jhotadhari.reactnative.mapsforge.vtm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

/** Tiles with 1 arc second: 3601 rows and columns. */
public class HgtOneArcSecondTest {

	private static final int SIZE = 3601;
	private static final long BYTES = (long) SIZE * SIZE * 2;

	/** Height = row + column, so that every position has a known height. */
	private static byte[] bytes;

	@BeforeClass
	public static void createTile() {
		ByteBuffer buf = ByteBuffer.allocate( (int) BYTES );
		for ( int row = 0; row < SIZE; row++ ) {
			for ( int col = 0; col < SIZE; col++ ) {
				buf.putShort( (short) ( row + col ) );
			}
		}
		bytes = buf.array();
	}

	private static void assertTile( HgtGrid grid ) {
		assertEquals( SIZE, grid.size() );
		assertEquals( 0, grid.get( 0, 0 ) );
		assertEquals( 3600, grid.get( 0, 3600 ) );
		assertEquals( 7200, grid.get( 3600, 3600 ) );
	}

	@Test
	public void interpolatesBetweenSamplesOneArcSecondApart() {
		HgtGrid grid = new MappedHgtGrid( ByteBuffer.wrap( bytes ) );
		double arcSec = 1. / 3600;

		assertTile( grid );
		// Row 0 is the north edge.
		assertEquals( 0, HgtInterpolator.interpolateExact( grid, 48 - 1e-12, 11 ), 1e-6 );
		assertEquals( 7200, HgtInterpolator.interpolateExact( grid, 47, 12 - 1e-12 ), 1e-5 );
		assertEquals( 3600, HgtInterpolator.interpolateExact( grid, 47.5, 11.5 ), 1e-6 );
		// Half a sample east and a quarter south of (1800, 1800).
		assertEquals( 3600.75, HgtInterpolator.interpolateExact( grid, 47.5 - arcSec / 4, 11.5 + arcSec / 2 ), 1e-6 );
	}

	@Test
	public void readsAStreamOfKnownLength() throws IOException {
		assertTile( ArrayHgtGrid.read( new ByteArrayInputStream( bytes ), BYTES ) );
	}

	@Test
	public void readsAStreamOfUnknownLength() throws IOException {
		assertTile( ArrayHgtGrid.read( new ByteArrayInputStream( bytes ), -1 ) );
	}

	@Test
	public void readsAStreamThatReturnsOddChunks() throws IOException {
		InputStream chunked = new FilterInputStream( new ByteArrayInputStream( bytes ) ) {
			@Override
			public int read( byte[] b ) throws IOException {
				return super.read( b, 0, Math.min( b.length, 4093 ) );
			}
		};

		assertTile( ArrayHgtGrid.read( chunked, -1 ) );
	}

	@Test
	public void cacheKeepsOneArrayBackedTileAboveTheByteBudget() throws IOException {
		HgtTileCache cache = new HgtTileCache( 10, 12L * 1024 * 1024 );
		HgtGrid grid = ArrayHgtGrid.read( new ByteArrayInputStream( bytes ), BYTES );
		assertEquals( BYTES, grid.heapBytes() );

		cache.put( "a", grid );
		assertNotNull( cache.get( "a" ) );

		cache.put( "b", ArrayHgtGrid.read( new ByteArrayInputStream( bytes ), BYTES ) );
		assertNull( cache.get( "a" ) );
		assertNotNull( cache.get( "b" ) );
		assertEquals( BYTES, cache.heapBytes() );
	}

	@Test
	public void cacheKeepsSeveralMappedTiles() {
		HgtTileCache cache = new HgtTileCache( 10, 12L * 1024 * 1024 );
		for ( int i = 0; i < 10; i++ ) {
			cache.put( "tile" + i, new MappedHgtGrid( ByteBuffer.wrap( bytes ) ) );
		}

		assertEquals( 10, cache.size() );
		assertEquals( 10 * MappedHgtGrid.HEAP_BYTES, cache.heapBytes() );
	}
}
