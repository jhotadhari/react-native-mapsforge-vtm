package com.jhotadhari.reactnative.mapsforge.vtm.hillshading;

import org.mapsforge.map.layer.hills.AdaptiveClasyHillShading;
import org.mapsforge.map.layer.hills.HgtFileInfo;

/**
 * {@link AdaptiveClasyHillShading} that decides for each tile whether the resolution may be doubled
 * ({@code isHqEnabled}), because a folder can hold tiles with 1 and with 3 arc seconds.
 *
 * <p>Doubled, a tile with 1 arc second is a bitmap of 7200 x 7200 pixels, about 52 MB.</p>
 */
public class PerTileHqClasyHillShading extends AdaptiveClasyHillShading {

	/** Samples per degree of a tile with 1 arc second. */
	private static final int ONE_ARC_SECOND_AXIS_LEN = 3600;

	private final boolean isHqEnabled1ArcSec;

	public PerTileHqClasyHillShading( ClasyParams clasyParams, boolean isHqEnabled, boolean isHqEnabled1ArcSec ) {
		super( clasyParams, isHqEnabled );
		this.isHqEnabled1ArcSec = isHqEnabled1ArcSec;
	}

	// Output size, algorithm and cache tag of mapsforge all follow from this factor.
	@Override
	public int getQualityFactor( HgtFileInfo hgtFileInfo, int zoomLevel, double pxPerLat, double pxPerLon ) {
		int factor = super.getQualityFactor( hgtFileInfo, zoomLevel, pxPerLat, pxPerLon );
		if ( factor > 1 && ! isHqEnabled1ArcSec && getInputAxisLen( hgtFileInfo ) >= ONE_ARC_SECOND_AXIS_LEN ) {
			return 1;
		}
		return factor;
	}
}
