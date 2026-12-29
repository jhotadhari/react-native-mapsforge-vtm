package com.jhotadhari.reactnative.mapsforge.vtm;

import android.util.Log;

import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactContextBaseJavaModule;
import com.facebook.react.bridge.ReadableMap;
import com.facebook.react.bridge.UiThreadUtil;

import org.oscim.android.MapView;
import org.oscim.layers.Layer;
import org.oscim.layers.tile.TileLayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class LayerHelper {

	protected final ReactContextBaseJavaModule module;
	protected final ReactApplicationContext reactContext;

	// Shared registry across all layer-type modules (LayerMarker, LayerPath,
	// LayerBitmapTile, etc.), each of which owns its own LayerHelper instance.
	// Maps nativeNodeHandle -> uuid -> Layer for uuid-based lookups.
	// Populated by MapMutationQueue after successful add/remove; reads are
	// delegated to MapMutationQueue.getKnownLayers().
	public LayerHelper( ReactContextBaseJavaModule module, ReactApplicationContext reactContext ) {
		this.module = module;
		this.reactContext = reactContext;
	}

	// ------------------------------------------------------------------
	// Layer lookup (still static — shared across all helper instances)
	// ------------------------------------------------------------------

	public static Layer getLayer( int nativeNodeHandle, String uuid ) {
		MapMutationQueue queue = MapMutationQueue.getInstance(nativeNodeHandle);
		if (null == queue) {
			return null;
		}
		return queue.getKnownLayers().get(uuid);
	}

	// ------------------------------------------------------------------
	// Tile memory cache commands (layer-level)
	// ------------------------------------------------------------------

	/**
	 * Prune the in-memory tile cache of a single layer down to at most
	 * {@code maxTiles} tiles. Runs on the UI thread (vtm's map thread) —
	 * the underlying eviction is not thread-safe.
	 */
	public static void pruneTileMemoryCache( int nativeNodeHandle, String uuid, int maxTiles, Promise promise ) {
		Layer layer = getLayer( nativeNodeHandle, uuid );
		if ( null == layer ) {
			Utils.promiseReject( promise, "Layer not found" );
			return;
		}
		if ( ! ( layer instanceof TileLayer ) ) {
			Utils.promiseReject( promise, "Layer does not hold a tile cache" );
			return;
		}
		final TileLayer tileLayer = (TileLayer) layer;
		UiThreadUtil.runOnUiThread( () -> {
			try {
				tileLayer.pruneTileMemoryCache( maxTiles );
				promise.resolve( null );
			} catch ( Exception e ) {
				Utils.promiseReject( promise, e.getMessage() );
			}
		} );
	}

	/**
	 * Clear the in-memory tile cache of a single layer (tile bitmaps and
	 * GL resources). Runs on the UI thread (vtm's map thread).
	 */
	public static void clearTileMemoryCache( int nativeNodeHandle, String uuid, Promise promise ) {
		Layer layer = getLayer( nativeNodeHandle, uuid );
		if ( null == layer ) {
			Utils.promiseReject( promise, "Layer not found" );
			return;
		}
		if ( ! ( layer instanceof TileLayer ) ) {
			Utils.promiseReject( promise, "Layer does not hold a tile cache" );
			return;
		}
		final TileLayer tileLayer = (TileLayer) layer;
		UiThreadUtil.runOnUiThread( () -> {
			try {
				tileLayer.clearTileMemoryCache();
				promise.resolve( null );
			} catch ( Exception e ) {
				Utils.promiseReject( promise, e.getMessage() );
			}
		} );
	}

	public Map<String, Layer> getLayers( int nativeNodeHandle ) {
		MapView mapView = Utils.getMapView(reactContext, nativeNodeHandle);
		if (null == mapView) {
			return null;
		}
		MapMutationQueue queue = MapMutationQueue.get(nativeNodeHandle, mapView);
		return queue.getKnownLayers();
	}

	// ------------------------------------------------------------------
	// Async add/remove via MapMutationQueue
	// ------------------------------------------------------------------

	/**
	 * Enqueues a layer for addition at the end of the JS-managed layer block.
	 * The returned future resolves with the uuid once the layer is on the map.
	 *
	 * <p>The caller is responsible for generating the uuid (or passing null to
	 * have one generated). All geometry setup should be done before this call
	 * or chained on the returned future — the layer only needs to be on the map
	 * by the time the JS promise resolves.
	 */
	public CompletableFuture<String> addLayerAsync(Layer layer, ReadableMap params, String uuid) {
		if (!Utils.rMapHasKey(params, "nativeNodeHandle")) {
			CompletableFuture<String> f = new CompletableFuture<>();
			f.completeExceptionally(new IllegalArgumentException("Missing nativeNodeHandle"));
			return f;
		}
		int nativeNodeHandle = params.getInt("nativeNodeHandle");
		MapView mapView = Utils.getMapView(reactContext, nativeNodeHandle);
		if (null == mapView) {
			// Teardown race — JS dispatched a layer command while the
			// Activity/map is being destroyed. Log quietly; the JS side
			// swallows "Unable to find mapView" rejections.
			Log.d("ReactNative", "LayerHelper.addLayerAsync: map view not found (teardown)");
			LayerStackController.discard(layer);
			CompletableFuture<String> f = new CompletableFuture<>();
			f.completeExceptionally(new RuntimeException("Unable to find mapView"));
			return f;
		}

		String resolvedUuid = uuid != null ? uuid : UUID.randomUUID().toString();

		// Optional absolute target order (bottom → top) carried by the create.
		// Dedicated layers don't send it today — they append and the scene's
		// reorderLayers places them. Shared-layer managers pass their plan
		// directly via MapMutationQueue.enqueueAddLayer, not through here.
		java.util.List<String> desiredOrder = Utils.rMapGetStringList(params, "layerUuids");

		MapMutationQueue queue = MapMutationQueue.get(nativeNodeHandle, mapView);
		CompletableFuture<String> future = queue.enqueueAddLayer(layer, resolvedUuid, desiredOrder);

		return future;
	}

	public CompletableFuture<String> addLayerAsync(Layer layer, ReadableMap params) {
		return addLayerAsync(layer, params, UUID.randomUUID().toString());
	}

	/**
	 * Enqueues a layer for removal. The returned future resolves once the layer
	 * is off the map.
	 */
	public CompletableFuture<Void> removeLayerAsync(ReadableMap params) {
		if (!Utils.rMapHasKey(params, "uuid") || !Utils.rMapHasKey(params, "nativeNodeHandle")) {
			CompletableFuture<Void> f = new CompletableFuture<>();
			f.completeExceptionally(new IllegalArgumentException("Missing uuid or nativeNodeHandle"));
			return f;
		}

		int nativeNodeHandle = params.getInt("nativeNodeHandle");
		String uuid = params.getString("uuid");
		MapView mapView = Utils.getMapView(reactContext, nativeNodeHandle);
		if (null == mapView) {
			// Teardown race — see addLayerAsync above.
			Log.d("ReactNative", "LayerHelper.removeLayerAsync: map view not found (teardown)");
			CompletableFuture<Void> f = new CompletableFuture<>();
			f.completeExceptionally(new RuntimeException("Unable to find mapView"));
			return f;
		}

		MapMutationQueue queue = MapMutationQueue.get(nativeNodeHandle, mapView);
		return queue.enqueueRemoveLayer(uuid);
	}

	/**
	 * Async removal with promise plumbing: resolves with the removed uuid,
	 * rejects with the failure message.
	 */
	public void removeLayerResolving( ReadableMap params, Promise promise ) {
		// Validate + read the uuid once, on the caller's thread — the async
		// completion (thenRun) runs on the UI thread and must not re-read the
		// same ReadableMap key across threads.
		if ( !Utils.rMapHasKey( params, "uuid" ) || !Utils.rMapHasKey( params, "nativeNodeHandle" ) ) {
			Utils.promiseReject( promise, "Missing uuid or nativeNodeHandle" );
			return;
		}
		final String uuid = params.getString( "uuid" );
		removeLayerAsync( params )
			.thenRun( () -> promise.resolve( uuid ) )
			.exceptionally( t -> {
				Utils.promiseReject( promise, t.getMessage() );
				return null;
			} );
	}
}
