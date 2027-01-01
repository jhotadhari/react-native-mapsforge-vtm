package com.jhotadhari.reactnative.mapsforge.vtm.layer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.facebook.react.bridge.WritableMap;
import com.facebook.react.bridge.WritableNativeMap;
import com.jhotadhari.reactnative.mapsforge.vtm.ScreenHit;
import com.jhotadhari.reactnative.mapsforge.vtm.Utils;

import org.locationtech.jts.geom.CoordinateSequence;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.LineString;
import org.oscim.core.GeoPoint;
import org.oscim.event.Gesture;
import org.oscim.event.MotionEvent;
import org.oscim.layers.vector.geometries.Drawable;
import org.oscim.map.Map;
import org.oscim.utils.SpatialIndex;
import org.oscim.utils.geom.GeomBuilder;

public class VectorLayer extends org.oscim.layers.vector.VectorLayer {

	/**
	 * Notified whenever a gesture (or a manual trigger) hits this layer's geometry.
	 * Implemented by the owning module, so it can emit the event through its own
	 * codegen EventEmitter without this layer needing a reference to the TurboModule.
	 */
	public interface GestureListener {
		void onGesture( String type, WritableMap params );
	}

	/**
	 * Resolves which uuid a hit-tested {@link Drawable} belongs to.
	 * When set, {@link #containsGetResponse} returns the resolved uuid
	 * instead of the layer's own {@link #mUuid}. Used by
	 * {@code PathLayerManager} so gesture events carry the correct
	 * per-component entry uuid even though all path entries share a
	 * single {@code VectorLayer}.
	 */
	@FunctionalInterface
	public interface UuidResolver {
		String resolveUuid(Drawable hitDrawable);
	}

	protected final String mUuid;
	protected Boolean mSupportsGestures;
	protected final GestureListener mGestureListener;
	protected float mGestureScreenDistance = 30f;
	@Nullable
	protected UuidResolver mUuidResolver;

	public VectorLayer( Map map, SpatialIndex<Drawable> index ) {
		super( map, index );
		mUuid = null;
		mSupportsGestures = false;
		mGestureListener = null;
	}

	public VectorLayer( Map map ) {
		super( map );
		mUuid = null;
		mSupportsGestures = false;
		mGestureListener = null;
	}

	public VectorLayer( Map map, String uuid, Boolean supportsGestures, GestureListener gestureListener, float gestureScreenDistance ) {
		super( map );
		mUuid = uuid;
		mSupportsGestures = supportsGestures;
		mGestureListener = gestureListener;
		mGestureScreenDistance = gestureScreenDistance;
	}

	public void setGestureScreenDistance( float gestureScreenDistance ) {
		mGestureScreenDistance = gestureScreenDistance;
	}

	public float getGestureScreenDistance() {
		return mGestureScreenDistance;
	}

	public GestureListener getGestureListener() {
		return mGestureListener;
	}

	public boolean getSupportsGestures() {
		return mSupportsGestures;
	}

	public void setSupportsGestures( boolean supportsGestures ) {
		mSupportsGestures = supportsGestures;
	}

	@Nullable
	public UuidResolver getUuidResolver() {
		return mUuidResolver;
	}

	public void setUuidResolver( @Nullable UuidResolver resolver ) {
		mUuidResolver = resolver;
	}

	/**
	 * Drops all previously drawn geometries (mDrawables, inherited from the jts VectorLayer)
	 * so callers can redraw new geometry in place, without replacing this Layer instance on
	 * the map (which would need re-binding gesture/update listeners, see Layers#set).
	 */
	public synchronized void clearDrawables() {
		mDrawables.clear();
	}

	@Override
	public boolean onGesture( Gesture g, MotionEvent e ) {
		if ( mGestureListener == null || ! mSupportsGestures ) {
			return false;
		}
		// Determine gesture type BEFORE the expensive hit-test so Move/Press
		// events (which fire continuously during panning) return immediately.
		// Gesture.Press fires on every raw touch-down (before it's known to be a
		// tap vs. the start of a pan/drag) — consuming it here would swallow the
		// down event before it reaches MapEventLayer and break map panning.
		// Gesture.Tap only fires once a single tap is confirmed, mirroring how
		// ItemizedLayer (markers) detects taps.
		String type = null;
		if ( g instanceof Gesture.DoubleTap ) {
			type = "doubleTap";
		} else if ( g instanceof Gesture.LongPress ) {
			type = "longPress";
		} else if ( g instanceof Gesture.Tap ) {
			type = "press";
		}
		if ( null == type ) {
			return false; // Move, Press, or unrecognized — skip the hit-test
		}
		WritableMap params = containsGetResponse( e.getX(), e.getY() );
		if (  null != params ) {
			// Add type
			params.putString( "type", type );
			// Add eventPosition
			GeoPoint eventPoint = mMap.viewport().fromScreenPoint( e.getX(), e.getY() );
			params.putArray( "eventPosition", Utils.positionToWritableArray(
				eventPoint.getLongitude(),
				eventPoint.getLatitude(),
				null
			) );
			mGestureListener.onGesture( type, params );
			return true;
		}
		return false;
	}

	public synchronized WritableMap containsGetResponse( float x, float y ) {
		GeoPoint geoPoint = mMap.viewport().fromScreenPoint( x, y );
		org.locationtech.jts.geom.Point point = new GeomBuilder().point( geoPoint.getLongitude(), geoPoint.getLatitude() ).toPoint();
		float distance = getCoordinateDistanceFromScreenDistance( x, y, mGestureScreenDistance );
		for ( Drawable drawable : tmpDrawables ) {
			// Instead of buffer(d).contains(), which allocates a buffered polygon
			// per drawable. Compares the envelopes first, so lines that are far
			// away are cheap however many points they have.
			if ( drawable.getGeometry().isWithinDistance( point, distance ) ) {
				org.locationtech.jts.geom.Coordinate nearest = ScreenHit.nearest( mMap.viewport(), drawable.getGeometry(), point, x, y, mGestureScreenDistance );
				if ( null == nearest ) {
					continue;
				}
				WritableMap params = new WritableNativeMap();
				params.putString( "uuid", mUuidResolver != null
						? mUuidResolver.resolveUuid( drawable )
						: mUuid );
				// Distance
				params.putDouble( "distance", drawable.getGeometry().distance( point ) );
				// Nearest point
				params.putArray( "nearestPoint", Utils.positionToWritableArray(
					nearest.x,
					nearest.y,
					null
				) );
				return params;
			}
		}
		return null;
	}

	/**
	 * On the 3D ground, tiles are only drawn again where a stamp changed. vtm
	 * compares lines with more than two points by identity. They are often
	 * created again with the same content, for example the unchanged parts of a
	 * line that was edited, so compare their positions instead.
	 */
	@Override
	protected int getStamp( Drawable d ) {
		Geometry geometry = d.getGeometry();
		if ( !( geometry instanceof LineString ) || geometry.getNumPoints() <= 2 ) {
			return super.getStamp( d );
		}
		int stamp = 31 * System.identityHashCode( d.getStyle() ) + d.getPriority();
		CoordinateSequence positions = ( (LineString) geometry ).getCoordinateSequence();
		for ( int i = 0; i < positions.size(); i++ ) {
			stamp = 31 * stamp + Double.hashCode( positions.getX( i ) );
			stamp = 31 * stamp + Double.hashCode( positions.getY( i ) );
		}
		return stamp;
	}

	private float getCoordinateDistanceFromScreenDistance( float x, float y, float screenDistance ) {
		return ScreenHit.toDegrees( mMap.viewport(), x, y, screenDistance );
	}
}
