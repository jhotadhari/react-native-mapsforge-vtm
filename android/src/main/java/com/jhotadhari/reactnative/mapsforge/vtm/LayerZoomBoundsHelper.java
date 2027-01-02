package com.jhotadhari.reactnative.mapsforge.vtm;

import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactContextBaseJavaModule;
import com.facebook.react.bridge.ReadableMap;
import com.facebook.react.bridge.UiThreadUtil;

import org.oscim.android.MapView;
import org.oscim.core.MapPosition;
import org.oscim.event.Event;
import org.oscim.layers.Layer;
import org.oscim.map.Map;

import java.lang.ref.WeakReference;
import java.util.HashMap;

public class LayerZoomBoundsHelper extends LayerHelper {

	/**
	 * By uuid of the layer: a module has one helper for all its layers, on all maps.
	 * Only used on the UI thread.
	 */
	private final java.util.Map<String, Map.UpdateListener> updateListeners = new HashMap<>();

	public LayerZoomBoundsHelper( ReactContextBaseJavaModule module, ReactApplicationContext reactContext ) {
		super( module, reactContext );
	}

	@Override
	public java.util.concurrent.CompletableFuture<Void> removeLayerAsync( ReadableMap params ) {
		if ( ! Utils.rMapHasKey( params, "nativeNodeHandle" ) || ! Utils.rMapHasKey( params, "uuid" ) ) {
			return super.removeLayerAsync( params );
		}
		removeUpdateListener( params.getInt( "nativeNodeHandle" ), params.getString( "uuid" ) );
		return super.removeLayerAsync( params );
	}

	public void updateEnabledZoomMinMax( ReadableMap params, Promise promise ) {
		try {
			if ( ! Utils.rMapHasKey( params, "uuid" ) || ! Utils.rMapHasKey( params, "nativeNodeHandle" ) ) {
				Utils.promiseReject( promise,"Undefined uuid or nativeNodeHandle" ); return;
			}

			// Get params, assign defaults.
			int enabledZoomMin = Utils.rMapHasKey( params, "enabledZoomMin" ) ? (int) params.getDouble( "enabledZoomMin" ) : (int) module.getConstants().get( "enabledZoomMin"  );
			int enabledZoomMax = Utils.rMapHasKey( params, "enabledZoomMax" ) ? (int) params.getDouble( "enabledZoomMax" ) : (int) module.getConstants().get( "enabledZoomMax"  );

			updateUpdateListener(
				params.getInt( "nativeNodeHandle" ),
				params.getString( "uuid" ),
				enabledZoomMin,
				enabledZoomMax
			);

			// Resolve uuid
			promise.resolve( params.getString( "uuid" ) );
		} catch( Exception e ) {
			e.printStackTrace();
			Utils.promiseReject( promise,e.getMessage() );
		}
	}

	public void updateEnabled(
		Layer layer,
		int enabledZoomMin,
		int enabledZoomMax,
		int zoomLevel
	) {
		layer.setEnabled( zoomLevel <= enabledZoomMax && zoomLevel >= enabledZoomMin );
	}

	// vtm fires map events on the UI thread and its EventDispatcher is not thread safe, so
	// listeners are bound and unbound there. Posted tasks run in the order they were posted.
	// The removal of a layer can still run first, when MapMutationQueue had posted its flush
	// already: the listener then calls setEnabled() on a removed layer, which does no harm.

	public void removeUpdateListener( int nativeNodeHandle, String uuid ) {
		UiThreadUtil.runOnUiThread( () -> unbindUpdateListener( nativeNodeHandle, uuid ) );
	}

	public void updateUpdateListener(
		int nativeNodeHandle,
		String uuid,
		int enabledZoomMin,
		int enabledZoomMax
	) {
		UiThreadUtil.runOnUiThread( () -> bindUpdateListener( nativeNodeHandle, uuid, enabledZoomMin, enabledZoomMax ) );
	}

	private void unbindUpdateListener( int nativeNodeHandle, String uuid ) {
		Map.UpdateListener updateListener = updateListeners.remove( uuid );
		MapView mapView = Utils.getMapView( reactContext, nativeNodeHandle );
		// Without a map view the map is gone, and its listeners with it.
		if ( null != mapView && null != updateListener ) {
			mapView.map().events.unbind( updateListener );
		}
	}

	private void bindUpdateListener(
		int nativeNodeHandle,
		String uuid,
		int enabledZoomMin,
		int enabledZoomMax
	) {
		MapView mapView = Utils.getMapView( reactContext, nativeNodeHandle );
		if ( null == mapView ) { return; }

		unbindUpdateListener( nativeNodeHandle, uuid );
		Layer layer = getLayers( nativeNodeHandle ).get( uuid );
		if ( null == layer ) { return; }

		// Weak: when a map goes away without its layers being removed, this entry stays, but
		// must not keep the layer, and with it the map and its view.
		WeakReference<Layer> layerRef = new WeakReference<>( layer );
		Map.UpdateListener updateListener = new Map.UpdateListener() {
			@Override
			public void onMapEvent( Event e, MapPosition mapPosition ) {
				Layer layer = layerRef.get();
				if ( null == layer ) { return; }
				updateEnabled( layer, enabledZoomMin, enabledZoomMax, mapPosition.getZoomLevel() );
			}
		};
		updateListeners.put( uuid, updateListener );
		mapView.map().events.bind( updateListener );
		updateEnabled( layer, enabledZoomMin, enabledZoomMax, mapView.map().getMapPosition().getZoomLevel() );
		mapView.map().updateMap();
	}

}
