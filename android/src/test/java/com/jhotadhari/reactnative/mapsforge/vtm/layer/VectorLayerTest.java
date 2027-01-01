package com.jhotadhari.reactnative.mapsforge.vtm.layer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.oscim.layers.vector.geometries.LineDrawable;
import org.oscim.layers.vector.geometries.Style;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Stamps decide which tiles of the 3D ground are drawn again. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class VectorLayerTest {

	private final VectorLayer layer = mock( VectorLayer.class, CALLS_REAL_METHODS );
	private final Style style = Style.builder().build();

	private int stamp( Style style, int priority, double... lonLat ) {
		LineDrawable drawable = new LineDrawable( lonLat, style );
		drawable.setPriority( priority );
		return layer.getStamp( drawable );
	}

	@Test
	public void sameLineCreatedAgainHasTheSameStamp() {
		assertEquals( stamp( style, 1, 1, 2, 3, 4, 5, 6 ), stamp( style, 1, 1, 2, 3, 4, 5, 6 ) );
		assertEquals( stamp( style, 1, 1, 2, 3, 4 ), stamp( style, 1, 1, 2, 3, 4 ) );
	}

	@Test
	public void stampChangesWithTheLook() {
		int stamp = stamp( style, 1, 1, 2, 3, 4, 5, 6 );
		assertNotEquals( stamp, stamp( style, 1, 1, 2, 3, 4, 5, 7 ) );
		assertNotEquals( stamp, stamp( style, 1, 1, 2, 3, 4, 5, 6, 7, 8 ) );
		assertNotEquals( stamp, stamp( style, 2, 1, 2, 3, 4, 5, 6 ) );
		assertNotEquals( stamp, stamp( Style.builder().build(), 1, 1, 2, 3, 4, 5, 6 ) );
	}
}
