package com.jhotadhari.reactnative.mapsforge.vtm.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import com.facebook.react.bridge.JavaOnlyMap;
import com.facebook.react.bridge.ReadableMap;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mapsforge.map.layer.hills.DemFile;
import org.mapsforge.map.layer.hills.HgtFileInfo;
import org.mapsforge.map.layer.hills.ShadingAlgorithm;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith( RobolectricTestRunner.class )
@Config( sdk = 33 )
public class LayerHillshadingAlgorithmTest {

	private static final String ADAPTIVE = "AdaptiveClasyHillShading";

	/** Tile pixels per degree when zoomed in far: more than the data has, so it may be doubled. */
	private static final double ZOOMED_IN = 100_000;

	private static HgtFileInfo info( int size ) {
		return new HgtFileInfo( (DemFile) null, 47, 11, 48, 12, (long) size * size * 2 ) {
		};
	}

	private static int outputAxisLen( LayerHillshading.ShadingAlgorithmResult result, int size, double pxPerDeg ) {
		ShadingAlgorithm algorithm = result.shadingAlgorithm;
		return algorithm.getOutputAxisLen( info( size ), 16, pxPerDeg, pxPerDeg );
	}

	private static LayerHillshading.ShadingAlgorithmResult build( ReadableMap options ) {
		return LayerHillshading.buildShadingAlgorithm( ADAPTIVE, options, 90 );
	}

	@Test
	public void doublesThreeButNotOneArcSecondByDefault() {
		for ( ReadableMap options : new ReadableMap[] { null, JavaOnlyMap.of( "isHqEnabled", true ) } ) {
			assertEquals( 2400, outputAxisLen( build( options ), 1201, ZOOMED_IN ) );
			assertEquals( 3600, outputAxisLen( build( options ), 3601, ZOOMED_IN ) );
		}
	}

	@Test
	public void decidesPerTile() {
		LayerHillshading.ShadingAlgorithmResult result = build( null );

		assertEquals( 3600, outputAxisLen( result, 3601, ZOOMED_IN ) );
		assertEquals( 2400, outputAxisLen( result, 1201, ZOOMED_IN ) );
		assertEquals( 3600, outputAxisLen( result, 3601, ZOOMED_IN ) );
	}

	@Test
	public void reportsTheSizeInBytesAndTheCacheTagAccordingly() {
		ShadingAlgorithm algorithm = build( null ).shadingAlgorithm;
		HgtFileInfo oneArcSec = info( 3601 );

		assertEquals( 3602L * 3602L, algorithm.getOutputSizeBytes( oneArcSec, 1, 16, ZOOMED_IN, ZOOMED_IN ) );
		assertEquals( 1, algorithm.getCacheTagBin( oneArcSec, 16, ZOOMED_IN, ZOOMED_IN ) );
	}

	@Test
	public void theOptionAllowsDoublingOneArcSecond() {
		LayerHillshading.ShadingAlgorithmResult result = build( JavaOnlyMap.of( "isHqEnabled1ArcSec", true ) );

		assertEquals( 7200, outputAxisLen( result, 3601, ZOOMED_IN ) );
		assertEquals( 2400, outputAxisLen( result, 1201, ZOOMED_IN ) );
	}

	@Test
	public void theOptionDoesNothingWithoutIsHqEnabled() {
		LayerHillshading.ShadingAlgorithmResult result = build( JavaOnlyMap.of( "isHqEnabled", false, "isHqEnabled1ArcSec", true ) );

		assertEquals( 3600, outputAxisLen( result, 3601, ZOOMED_IN ) );
		assertEquals( 1200, outputAxisLen( result, 1201, ZOOMED_IN ) );
		assertEquals( build( JavaOnlyMap.of( "isHqEnabled", false ) ).dbname, result.dbname );
	}

	@Test
	public void zoomedOutStaysAsItWas() {
		double zoomedOut = 900;
		int withOption = outputAxisLen( build( JavaOnlyMap.of( "isHqEnabled1ArcSec", true ) ), 3601, zoomedOut );

		assertEquals( 900, outputAxisLen( build( null ), 3601, zoomedOut ) );
		assertEquals( 900, withOption );
	}

	@Test
	public void theOptionIsPartOfTheCacheName() {
		String without = build( null ).dbname;

		assertNotEquals( without, build( JavaOnlyMap.of( "isHqEnabled1ArcSec", true ) ).dbname );
		assertEquals( without, build( JavaOnlyMap.of( "isHqEnabled1ArcSec", false ) ).dbname );
	}
}
