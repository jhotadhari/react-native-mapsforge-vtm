package com.jhotadhari.reactnative.mapsforge.vtm.views;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Draws its children into a picture that the map lays on the 3D terrain. As
 * long as the map doesn't show it (2D, or the terrain is still loading), it
 * shows the children itself, like any other view. UI thread only.
 */
public class TerrainCursorView extends ViewGroup {

	/** By the handle of the map. Map and cursor may be created in any order. */
	private static final Map<Integer, TerrainCursorView> cursors = new HashMap<>();

	private int mapHandle;
	@Nullable
	private Bitmap picture;
	private boolean updateScheduled;
	private final Runnable updateRunnable = this::updatePicture;

	public TerrainCursorView( Context context ) {
		super( context );
	}

	@Nullable
	static TerrainCursorView get( int mapHandle ) {
		return cursors.get( mapHandle );
	}

	/** @param mapHandle 0 for none */
	void setMapHandle( int mapHandle ) {
		if ( mapHandle == this.mapHandle ) {
			return;
		}
		int last = this.mapHandle;
		this.mapHandle = mapHandle;
		setShownByMap( false );
		if ( last != 0 && cursors.get( last ) == this ) {
			cursors.remove( last );
			notifyMap( last );
		}
		if ( mapHandle != 0 ) {
			cursors.put( mapHandle, this );
			notifyMap( mapHandle );
		}
	}

	private static void notifyMap( int mapHandle ) {
		MapFragment fragment = MapsforgeVtmView.getFragment( mapHandle );
		if ( fragment != null ) {
			fragment.updateTerrainCursor();
		}
	}

	/** A new object after each change, null as long as there is nothing to see. */
	@Nullable
	Bitmap getPicture() {
		return picture;
	}

	/**
	 * Hides the children by their alpha, which works without drawing this view again. Leaving them out
	 * in {@link #dispatchDraw} would need that, and Android can skip it: when something draws the screen
	 * into a bitmap in between, for example to blur it, a parent that is a hardware texture counts as
	 * up to date.
	 */
	void setShownByMap( boolean shownByMap ) {
		setAlpha( shownByMap ? 0 : 1 );
	}

	void destroy() {
		removeCallbacks( updateRunnable );
		setMapHandle( 0 );
		picture = null;
	}

	/** React Native lays out the children. */
	@Override
	protected void onLayout( boolean changed, int l, int t, int r, int b ) {
		if ( changed ) {
			scheduleUpdate();
		}
	}

	@Override
	public void onViewAdded( View child ) {
		super.onViewAdded( child );
		scheduleUpdate();
	}

	@Override
	public void onViewRemoved( View child ) {
		super.onViewRemoved( child );
		scheduleUpdate();
	}

	/** Something in a child has changed, for example an image was loaded. From Android 8 on. */
	@Override
	public void onDescendantInvalidated( @NonNull View child, @NonNull View target ) {
		super.onDescendantInvalidated( child, target );
		scheduleUpdate();
	}

	/** The same before Android 8. */
	@Override
	public ViewParent invalidateChildInParent( int[] location, Rect dirty ) {
		scheduleUpdate();
		return super.invalidateChildInParent( location, dirty );
	}

	private void scheduleUpdate() {
		if ( !updateScheduled ) {
			updateScheduled = true;
			postOnAnimation( updateRunnable );
		}
	}

	private void updatePicture() {
		updateScheduled = false;
		picture = null;
		if ( getWidth() > 0 && getHeight() > 0 && getChildCount() > 0 ) {
			picture = Bitmap.createBitmap( getWidth(), getHeight(), Bitmap.Config.ARGB_8888 );
			dispatchDraw( new Canvas( picture ) );
		}
		if ( mapHandle != 0 ) {
			notifyMap( mapHandle );
		}
	}
}
