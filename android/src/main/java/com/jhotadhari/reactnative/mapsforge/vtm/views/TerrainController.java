package com.jhotadhari.reactnative.mapsforge.vtm.views;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.jhotadhari.reactnative.mapsforge.vtm.ElevationReader;
import com.jhotadhari.reactnative.mapsforge.vtm.MapMutationQueue;
import com.jhotadhari.reactnative.mapsforge.vtm.Utils;

import org.mapsforge.map.layer.hills.DemFolder;
import org.oscim.android.MapView;
import org.oscim.android.canvas.AndroidBitmap;
import org.oscim.core.MapPosition;
import org.oscim.layers.tile.terrain.ElevationSource;
import org.oscim.layers.tile.terrain.TerrainLayer;
import org.oscim.layers.tile.terrain.TerrainRenderer;
import org.oscim.map.Globe;
import org.oscim.map.Map;

import java.util.Objects;

/**
 * 3D terrain and globe of one map. Belongs to the map and not to a layer
 * component: it changes how all layers are drawn, and has no place in their
 * order. UI thread only.
 */
class TerrainController {

	private static final String TAG = "TerrainController";

	private static final long MEMORY_CHECK_MS = 5000;

	/** Elevation files that are open at once. They are memory-mapped, so this costs no heap. */
	private static final int MAX_ELEVATION_TILES = 25;

	/**
	 * Without terrain, the layer is only there where the map is a globe: it takes memory, and hides
	 * buildings. It is added shortly before the map starts to bend, so that its textures are ready,
	 * and removed later than that, so that it doesn't come and go while zooming around one value.
	 */
	private static final double GLOBE_ADD_ZOOM = Globe.FLAT_ZOOM + 0.5;
	private static final double GLOBE_REMOVE_ZOOM = Globe.FLAT_ZOOM + 1;

	private final MapView mapView;
	private final int nativeNodeHandle;
	private final Runnable onLowMemory;
	private final Handler handler = new Handler( Looper.getMainLooper() );

	@Nullable
	private TerrainLayer layer;
	@Nullable
	private Source source;
	/** What {@link #layer} was created with. */
	private boolean layerGlobe;
	@Nullable
	private String layerHgtDirPath;

	private boolean terrain;
	private boolean globe;
	private float exaggeration = 1;
	@Nullable
	private String hgtDirPath;

	private final Runnable memoryCheck = this::checkMemory;
	private final Runnable apply = this::apply;
	private final Map.UpdateListener zoomListener = ( event, position ) -> {
		// Not here: layers must not change while the map tells its listeners.
		if ( isNeeded( position ) != ( layer != null ) ) {
			handler.removeCallbacks( apply );
			handler.post( apply );
		}
	};
	private boolean listensToZoom;
	private boolean resumed = true;
	private boolean destroyed;

	/** The picture that the layer has. */
	@Nullable
	private Bitmap cursorPicture;
	/** The terrain becomes ready on the GL thread, an event follows. */
	private final Map.UpdateListener mapListener = ( event, position ) -> updateCursorOwner();

	/**
	 * @param onLowMemory called while the map is visible, once until it is resumed or 3D is switched on
	 *                    again
	 */
	TerrainController( @NonNull MapView mapView, int nativeNodeHandle, @NonNull Runnable onLowMemory ) {
		this.mapView = mapView;
		this.nativeNodeHandle = nativeNodeHandle;
		this.onLowMemory = onLowMemory;
	}

	/**
	 * @param terrain    draw the ground with its heights
	 * @param globe      the map becomes a globe when zoomed out, also without terrain
	 * @param hgtDirPath null or empty for even ground
	 */
	void update( boolean terrain, boolean globe, float exaggeration, @Nullable String hgtDirPath ) {
		this.terrain = terrain;
		this.globe = globe;
		this.exaggeration = exaggeration;
		this.hgtDirPath = terrain ? hgtDirPath : null;
		listenToZoom( globe && !terrain );
		apply();
	}

	private void listenToZoom( boolean listen ) {
		if ( listen == listensToZoom ) {
			return;
		}
		listensToZoom = listen;
		if ( listen ) {
			mapView.map().events.bind( zoomListener );
		} else {
			mapView.map().events.unbind( zoomListener );
		}
	}

	private boolean isNeeded( MapPosition position ) {
		return terrain || globe && getGlobeZoom( position ) < ( layer == null ? GLOBE_ADD_ZOOM : GLOBE_REMOVE_ZOOM );
	}

	/** Zoom at the equator, where the globe has the same size. {@link Globe} counts like this. */
	private static double getGlobeZoom( MapPosition position ) {
		return position.getZoom() - Math.log( Math.cos( Math.toRadians( position.getLatitude() ) ) ) / Math.log( 2 );
	}

	private void apply() {
		handler.removeCallbacks( apply );
		if ( destroyed ) {
			return;
		}
		boolean needed = isNeeded( mapView.map().getMapPosition() );
		if ( layer != null && ( !needed || globe != layerGlobe || !Objects.equals( hgtDirPath, layerHgtDirPath ) ) ) {
			remove();
		}
		if ( !needed ) {
			return;
		}
		if ( layer == null ) {
			layerGlobe = globe;
			layerHgtDirPath = hgtDirPath;
			source = hgtDirPath == null || hgtDirPath.isEmpty() ? null : new Source( mapView.getContext(), hgtDirPath );
			layer = new TerrainLayer( mapView.map(), source, globe );
			layer.setExaggeration( exaggeration );
			// Its place doesn't matter. Behind the gesture layer, as that has to stay the first.
			mapView.map().layers().add( Math.min( 1, mapView.map().layers().size() ), layer );
			mapView.map().events.bind( mapListener );
			updateCursor();
			mapView.map().updateMap( true );
			scheduleMemoryCheck();
		} else {
			layer.setExaggeration( exaggeration );
		}
	}

	void updateCursor() {
		TerrainCursorView view = TerrainCursorView.get( nativeNodeHandle );
		Bitmap picture = view == null ? null : view.getPicture();
		if ( layer != null && picture != cursorPicture ) {
			cursorPicture = picture;
			layer.setCursor( picture == null ? null : new AndroidBitmap( picture ) );
		}
		updateCursorOwner();
	}

	/** Either the map draws the cursor, or the view does. */
	private void updateCursorOwner() {
		TerrainCursorView view = TerrainCursorView.get( nativeNodeHandle );
		if ( view != null ) {
			view.setShownByMap( layer != null && cursorPicture != null && layer.tileRenderer().isReady() );
		}
	}

	private void remove() {
		handler.removeCallbacks( memoryCheck );
		TerrainLayer old = layer;
		Source oldSource = source;
		layer = null;
		source = null;
		if ( old == null ) {
			return;
		}
		if ( oldSource != null ) {
			oldSource.close();
		}
		mapView.map().events.unbind( mapListener );
		cursorPicture = null;
		updateCursorOwner();
		mapView.map().layers().remove( old );
		MapMutationQueue.get( nativeNodeHandle, mapView ).releaseUnmanagedLayer( old );
		// After the frame that is being drawn, which would set the ground again. Labels are only placed
		// anew when the map moves, and those behind mountains have to come back.
		mapView.queueEvent( () -> {
			mapView.map().viewport().setGround( null );
			mapView.post( () -> {
				if ( !destroyed ) {
					mapView.map().events.fire( Map.POSITION_EVENT, mapView.map().getMapPosition() );
					mapView.map().updateMap( true );
				}
			} );
		} );
		mapView.map().updateMap( true );
	}

	/** The textures are drawn again with the first frame after {@link #onResume}. */
	void onPause() {
		resumed = false;
		handler.removeCallbacks( memoryCheck );
		if ( layer != null ) {
			TerrainRenderer renderer = (TerrainRenderer) layer.tileRenderer();
			mapView.queueEvent( renderer::releaseTextures );
		}
	}

	void onResume() {
		resumed = true;
		if ( layer != null ) {
			mapView.map().updateMap( true );
			scheduleMemoryCheck();
		}
	}

	/** When the map is destroyed, it detaches its layers itself. */
	void destroy() {
		destroyed = true;
		listenToZoom( false );
		handler.removeCallbacksAndMessages( null );
		if ( source != null ) {
			source.close();
		}
		layer = null;
		source = null;
		cursorPicture = null;
		mapView.map().events.unbind( mapListener );
		updateCursorOwner();
	}

	/**
	 * Since Android 14, visible apps are not told any more that memory runs low
	 * ({@code TRIM_MEMORY_RUNNING_*}), so this has to look itself.
	 */
	private void scheduleMemoryCheck() {
		handler.removeCallbacks( memoryCheck );
		handler.postDelayed( memoryCheck, MEMORY_CHECK_MS );
	}

	private void checkMemory() {
		if ( layer == null || !resumed ) {
			return;
		}
		ActivityManager manager = (ActivityManager) mapView.getContext().getSystemService( Context.ACTIVITY_SERVICE );
		ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
		manager.getMemoryInfo( info );
		if ( info.lowMemory ) {
			Log.w( TAG, "Low memory: " + ( info.availMem >> 20 ) + " MB available" );
			onLowMemory.run();
		} else {
			scheduleMemoryCheck();
		}
	}

	/** Opens the folder on a loader thread, as listing its files can take a while. */
	private static class Source implements ElevationSource {

		private final Context context;
		private final String hgtDirPath;
		private volatile ElevationReader reader;
		private boolean opened;
		private volatile boolean closed;

		Source( Context context, String hgtDirPath ) {
			this.context = context.getApplicationContext();
			this.hgtDirPath = hgtDirPath;
		}

		@Nullable
		private synchronized ElevationReader getReader() {
			if ( !opened && !closed ) {
				opened = true;
				try {
					DemFolder folder = Utils.buildDemFolder( hgtDirPath, context );
					if ( folder == null ) {
						Log.w( TAG, "No elevation files, the ground is even" );
					} else {
						ElevationReader r = new ElevationReader( folder );
						r.setCacheCapacity( MAX_ELEVATION_TILES );
						reader = r;
					}
				} catch ( RuntimeException e ) {
					Log.w( TAG, "Can't read the elevation files, the ground is even", e );
				}
				if ( closed && reader != null ) {
					reader.close();
				}
			}
			return reader;
		}

		@Override
		public double getElevation( double latitude, double longitude ) {
			ElevationReader r = closed ? null : getReader();
			return r == null ? Double.NaN : r.getElevationBlocking( longitude, latitude );
		}

		/** Doesn't wait for {@link #getReader}, which then closes the reader itself. */
		void close() {
			closed = true;
			ElevationReader r = reader;
			if ( r != null ) {
				r.close();
			}
		}
	}
}
