package com.jhotadhari.reactnative.mapsforge.vtm;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import org.oscim.android.MapView;
import org.oscim.layers.Layer;
import org.oscim.layers.tile.TileLayer;
import org.oscim.layers.tile.TileLayerShutdown;
import org.oscim.layers.tile.vector.VectorTileLayer;
import org.oscim.layers.tile.vector.labeling.LabelLayer;
import org.oscim.renderer.BucketRenderer;
import org.oscim.renderer.LayerRenderer;
import org.oscim.renderer.bucket.TextureItem;
import org.oscim.theme.IRenderTheme;
import org.oscim.theme.RenderTheme;
import org.oscim.theme.rule.Rule;
import org.oscim.theme.styles.AreaStyle;
import org.oscim.theme.styles.LineStyle;
import org.oscim.theme.styles.RenderStyle;
import org.oscim.tiling.ITileCache;
import org.oscim.tiling.TileSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Owns the ordering state of the JS-managed layer stack for one map view:
 * the uuid → Layer registry ({@link #getKnownLayers()}), absolute-plan
 * application via minimal-move reordering (LIS), and a post-apply
 * self-check.
 *
 * <p>All mutating methods run on the UI thread, called from
 * {@link MapMutationQueue#flush()} — the only place allowed to touch
 * {@code mapView.map().layers()}. {@link #getKnownLayers()} is safe for
 * read-only lookups from any thread.
 */
public class LayerStackController {

	private static final String TAG = "LayerStackController";

	/** Upper bound for waiting on a removed layer's loader threads. */
	private static final long AWAIT_LOADERS_MS = 15000;

	// Waits for the loader threads of removed layers, one layer at a time.
	private static final Executor AWAIT_EXECUTOR = Executors.newSingleThreadExecutor( runnable -> {
		Thread thread = new Thread( runnable, "LayerRelease" );
		thread.setDaemon( true );
		return thread;
	} );

	@NonNull
	private final MapView mapView;

	@NonNull
	private final Executor awaitExecutor;

	@NonNull
	private final Executor uiExecutor;

	/** Set by {@link #clear()}: the map is being torn down. */
	private volatile boolean mapDestroyed = false;

	// All JS-managed layers currently on this map (uuid -> Layer). Updated only
	// during flush, after the map manipulation is complete, so it always
	// reflects what is actually on the map. Used to distinguish JS-managed
	// from vtm-internal layers.
	@NonNull
	private final Map<String, Layer> knownLayers = new ConcurrentHashMap<>();

	// Tracks which uuids were part of the last applied plan, so a layer that's
	// genuinely new to the tracked set can receive CLEAR_EVENT (to (re-)schedule
	// its own tile jobs) without broadcasting a map-wide clear that would flash
	// already-loaded tile layers. UI-thread only.
	@NonNull
	private final Set<String> previouslyReorderedUuids = new HashSet<>();

	/** Result of the last {@link #verify(List)} call. Written on the UI
	 * thread, read from the TurboModule thread (debug dump) — volatile. */
	@Nullable
	private volatile VerifyResult lastVerifyResult;

	/** Signature of the last logged mismatch — dedupes the warning log. */
	@Nullable
	private String lastLoggedMismatch;

	/**
	 * Result of a self-check: does the applied stack match the target plan?
	 * Lists are defensive copies wrapped as unmodifiable — written on the UI
	 * thread, read from the TurboModule thread.
	 */
	public static class VerifyResult {
		public final boolean matches;
		@NonNull
		public final List<String> expectedUuids;
		@NonNull
		public final List<String> appliedUuids;
		/** JS-managed layers present on the map but absent from the plan —
		 * a non-zero value flags a partial/stale plan (diagnostic only). */
		public final int notInPlanCount;

		public VerifyResult(
			boolean matches,
			@NonNull List<String> expectedUuids,
			@NonNull List<String> appliedUuids,
			int notInPlanCount
		) {
			this.matches = matches;
			this.expectedUuids =
				Collections.unmodifiableList( new ArrayList<>( expectedUuids ) );
			this.appliedUuids =
				Collections.unmodifiableList( new ArrayList<>( appliedUuids ) );
			this.notInPlanCount = notInPlanCount;
		}
	}

	public LayerStackController( @NonNull MapView mapView ) {
		this( mapView, AWAIT_EXECUTOR, new Handler( Looper.getMainLooper() )::post );
	}

	@VisibleForTesting
	LayerStackController(
		@NonNull MapView mapView,
		@NonNull Executor awaitExecutor,
		@NonNull Executor uiExecutor
	) {
		this.mapView = mapView;
		this.awaitExecutor = awaitExecutor;
		this.uiExecutor = uiExecutor;
	}

	// ── Registry (thread-safe reads, UI-thread writes) ─────────────────

	/**
	 * Returns the map of all JS-managed layers currently on this map
	 * (uuid → Layer). Used by {@code LayerHelper.getLayer}/{@code getLayers}
	 * for uuid-based lookups and by plan application for order resolution.
	 */
	@NonNull
	public Map<String, Layer> getKnownLayers() {
		return knownLayers;
	}

	@Nullable
	public Layer getLayer( @NonNull String uuid ) {
		return knownLayers.get( uuid );
	}

	/** Registers a layer that was just added to the map. UI-thread only. */
	public void register( @NonNull Layer layer, @NonNull String uuid ) {
		knownLayers.put( uuid, layer );
	}

	/** Unregisters a removed layer. UI-thread only. */
	public void unregister( @NonNull String uuid ) {
		knownLayers.remove( uuid );
	}

	/**
	 * Removes all listed layers from the map (bulk teardown step of a flush)
	 * and releases their resources. UI-thread only.
	 */
	public void removeAll( @NonNull Set<String> removeUuids ) {
		if ( removeUuids.isEmpty() ) {
			return;
		}
		Map<Layer, String> layerToUuid = new HashMap<>();
		for ( Map.Entry<String, Layer> entry : knownLayers.entrySet() ) {
			layerToUuid.put( entry.getValue(), entry.getKey() );
		}
		int mapSize = mapView.map().layers().size();
		for ( int i = mapSize - 1; i >= 0; i-- ) {
			Layer layer = mapView.map().layers().get( i );
			String uuid = layerToUuid.get( layer );
			if ( uuid != null && removeUuids.contains( uuid ) ) {
				mapView.map().layers().remove( i );
			}
		}
		List<Layer> removedLayers = new ArrayList<>();
		for ( String uuid : removeUuids ) {
			Layer removed = knownLayers.remove( uuid );
			if ( removed != null ) {
				removedLayers.add( removed );
			}
			// A re-added fragment with the same deterministic uuid must be
			// treated as genuinely new again (re-receive CLEAR_EVENT).
			previouslyReorderedUuids.remove( uuid );
		}
		// Only after ALL of them are off the map.
		for ( Layer removed : removedLayers ) {
			releaseLayer( removed );
		}
	}

	// ── Absolute-plan application (UI-thread only) ─────────────────────

	/**
	 * Reorders the map's layers to match {@code orderedUuids} (bottom → top).
	 * Unknown uuids are silently skipped; the applied subset keeps the plan's
	 * relative order.
	 */
	public void applyPlan( @NonNull List<String> orderedUuids ) {
		List<Layer> orderedLayers = new ArrayList<>();
		// The RESOLVED subset of the plan — unknown uuids (e.g. a create
		// whose plan predates another layer's registration) are skipped,
		// and only resolved uuids participate in the CLEAR_EVENT dedup.
		List<String> resolvedUuids = new ArrayList<>();
		for ( String uuid : orderedUuids ) {
			Layer layer = knownLayers.get( uuid );
			if ( layer != null && mapView.map().layers().contains( layer ) ) {
				orderedLayers.add( layer );
				resolvedUuids.add( uuid );
			}
		}
		if ( orderedLayers.isEmpty() ) {
			// Empty plan (bulk remove, or nothing resolved yet) — still clear
			// the dedup set and run the self-check so the debug dump reflects
			// the true state (verify() computes notInPlanCount correctly for
			// a stale/partial plan, unlike a hand-synthesized zero).
			previouslyReorderedUuids.clear();
			verify( orderedUuids );
			return;
		}

		// Send CLEAR_EVENT to layers new to this ordered set so their own
		// tile jobs (re-)schedule without a map-wide clear that would flash
		// already-loaded tile layers. resolvedUuids is parallel to
		// orderedLayers, so the uuid for orderedLayers.get(i) is resolvedUuids.get(i).
		for ( int i = 0; i < orderedLayers.size(); i++ ) {
			Layer layer = orderedLayers.get( i );
			String layerUuid = resolvedUuids.get( i );
			if (
				!previouslyReorderedUuids.contains( layerUuid )
					&& layer instanceof org.oscim.map.Map.UpdateListener
			) {
				( (org.oscim.map.Map.UpdateListener) layer ).onMapEvent(
					org.oscim.map.Map.CLEAR_EVENT,
					mapView.map().getMapPosition()
				);
			}
		}
		previouslyReorderedUuids.clear();
		previouslyReorderedUuids.addAll( resolvedUuids );

		reorderMinimalMoves( orderedLayers );

		verify( orderedUuids );
	}

	// ── Self-check ──────────────────────────────────────────────────────

	/**
	 * Compares the JS-managed layer sequence actually on the map against the
	 * target plan and stores the result (surfaced by
	 * {@code MapContainer.getDebugLayerDump}). Logs a warning on mismatch,
	 * deduped by mismatch signature so repeated identical mismatches don't
	 * spam the log. UI-thread only.
	 *
	 * <p>The comparison covers the plan's RESOLVABLE relative order only:
	 * plan entries that don't resolve to a registered layer (not yet
	 * created, torn down) are ignored, and map layers absent from the plan
	 * (same-batch siblings, not-yet-planned layers) are ignored. A
	 * resolvable layer out of its planned position IS a mismatch.
	 */
	@NonNull
	public VerifyResult verify( @NonNull List<String> target ) {
		Map<Layer, String> layerToUuid = new HashMap<>();
		for ( Map.Entry<String, Layer> entry : knownLayers.entrySet() ) {
			layerToUuid.put( entry.getValue(), entry.getKey() );
		}

		// Expected: target uuids that resolve, in target order.
		List<String> expectedUuids = new ArrayList<>();
		Set<String> expectedSet = new HashSet<>();
		for ( String uuid : target ) {
			Layer layer = knownLayers.get( uuid );
			if ( layer != null && mapView.map().layers().contains( layer ) ) {
				expectedUuids.add( uuid );
				expectedSet.add( uuid );
			}
		}

		// Applied: the map's JS-managed sequence, filtered to that set.
		List<String> appliedUuids = new ArrayList<>();
		for ( int i = 0; i < mapView.map().layers().size(); i++ ) {
			String uuid = layerToUuid.get( mapView.map().layers().get( i ) );
			if ( uuid != null && expectedSet.contains( uuid ) ) {
				appliedUuids.add( uuid );
			}
		}

		boolean matches = expectedUuids.size() == appliedUuids.size();
		if ( matches ) {
			for ( int i = 0; i < expectedUuids.size(); i++ ) {
				if ( !expectedUuids.get( i ).equals( appliedUuids.get( i ) ) ) {
					matches = false;
					break;
				}
			}
		}

		// Diagnostic: JS-managed layers on the map that the target plan does
		// not mention at all — flags a partial/stale plan (present but absent
		// from expected).
		Set<String> targetSet = new HashSet<>( target );
		int notInPlanCount = 0;
		for ( int i = 0; i < mapView.map().layers().size(); i++ ) {
			String uuid = layerToUuid.get( mapView.map().layers().get( i ) );
			if ( uuid != null && !targetSet.contains( uuid ) ) {
				notInPlanCount++;
			}
		}

		VerifyResult result = new VerifyResult(
			matches,
			expectedUuids,
			appliedUuids,
			notInPlanCount
		);
		lastVerifyResult = result;

		if ( !matches ) {
			String signature =
				result.expectedUuids + " != " + result.appliedUuids;
			if ( !signature.equals( lastLoggedMismatch ) ) {
				lastLoggedMismatch = signature;
				Log.w( TAG, "Stack mismatch: expected=" + result.expectedUuids
					+ " applied=" + result.appliedUuids );
			}
		} else {
			// A healthy verify resets the dedup signature so the same mismatch
			// re-appearing after a healthy period is logged again.
			lastLoggedMismatch = null;
		}
		return result;
	}

	/** Result of the last self-check, or null when no plan was applied yet. */
	@Nullable
	public VerifyResult getLastVerifyResult() {
		return lastVerifyResult;
	}

	// ── Teardown ────────────────────────────────────────────────────────

	/**
	 * Synchronously removes a layer from the map, bypassing the async queue.
	 * Must only be called from the UI thread (e.g. during Fragment.onDestroy)
	 * when the async flush may never run because the map is being torn down.
	 */
	public void removeLayerSync( @NonNull String uuid ) {
		Layer layer = knownLayers.remove( uuid );
		previouslyReorderedUuids.remove( uuid );
		if ( layer != null && mapView.map() != null ) {
			mapView.map().layers().remove( layer );
			releaseLayer( layer );
		}
	}

	/**
	 * Clears all registry + self-check state (map teardown). UI-thread only.
	 *
	 * <p>The map detaches the layers that are still on it when it is destroyed,
	 * right after this. Only their disk caches are ours to close.
	 */
	public void clear() {
		mapDestroyed = true;
		for ( Layer layer : knownLayers.values() ) {
			if ( layer instanceof TileLayer ) {
				guarded( () -> disposeDiskCache( (TileLayer) layer ) );
			}
		}
		knownLayers.clear();
		previouslyReorderedUuids.clear();
		lastVerifyResult = null;
		lastLoggedMismatch = null;
	}

	/**
	 * Releases a layer that was created but never got on a map, e.g. because the
	 * map was destroyed in between. Its loader threads already run, but never
	 * had anything to load. Any thread.
	 */
	static void discard( @NonNull Layer layer ) {
		if ( !( layer instanceof TileLayer ) ) {
			return;
		}
		guarded( layer::onDetach );
		guarded( () -> disposeDiskCache( (TileLayer) layer ) );
	}

	// ── Internal helpers ────────────────────────────────────────────────

	/**
	 * Releases what a permanently removed layer still holds.
	 *
	 * <p>vtm's {@code Layers.remove()} only unbinds listeners. It never calls
	 * {@code onDetach()} (only a full map destroy does), so the loader threads
	 * of a removed tile layer would wait forever, and keep the layer's tiles,
	 * tile source and GL buffers alive with them.
	 *
	 * <p>The loader threads are signalled here, awaited on a background thread,
	 * and only then the rest is released, back on the UI thread. Otherwise the
	 * tiles would be cleared while a loader is still filling them.
	 *
	 * <p>Must NOT be called for a remove + re-add (see
	 * {@link #reorderMinimalMoves}): the layer can't be reused. UI-thread only.
	 */
	private void releaseLayer( @NonNull Layer layer ) {
		if ( layer instanceof LabelLayer ) {
			// Unlocks the parent layer's tiles that the labels still use.
			guarded( layer::onDetach );
			// The label textures and buffers of the last drawn frame. On the GL
			// thread, i.e. between frames: the next one won't include the layer,
			// while a running one would crash on the cleared buffers.
			LayerRenderer renderer = layer.getRenderer();
			if ( renderer instanceof BucketRenderer ) {
				mapView.queueEvent( () -> {
					if ( mapDestroyed ) {
						return;
					}
					synchronized ( renderer ) {
						guarded( () -> clearBuckets( (BucketRenderer) renderer ) );
					}
				} );
			}
			return;
		}
		if ( !( layer instanceof TileLayer ) ) {
			return;
		}
		TileLayer tileLayer = (TileLayer) layer;
		guarded( () -> TileLayerShutdown.stopLoaders( tileLayer ) );
		awaitExecutor.execute( () -> {
			try {
				if ( !TileLayerShutdown.awaitLoaders( tileLayer, AWAIT_LOADERS_MS ) ) {
					Log.w( TAG, "Loader threads of a removed layer are still busy" );
				}
			} catch ( InterruptedException e ) {
				Thread.currentThread().interrupt();
			}
			uiExecutor.execute( () -> finishRelease( tileLayer ) );
		} );
	}

	/**
	 * {@code renderer.buckets.clear()}, by reflection: extensions may shadow
	 * {@code RenderBuckets} (see strip-vtm-classes.gradle), and then the class
	 * is missing from this library's compile classpath.
	 */
	private static void clearBuckets( @NonNull BucketRenderer renderer ) {
		try {
			Object buckets = BucketRenderer.class.getField( "buckets" ).get( renderer );
			buckets.getClass().getMethod( "clear" ).invoke( buckets );
		} catch ( ReflectiveOperationException e ) {
			Log.w( TAG, "Clearing the buckets of a removed layer failed", e );
		}
	}

	private void finishRelease( @NonNull TileLayer tileLayer ) {
		// With the map its GL context is gone too. Handing buffers of the old
		// context to vtm's static pools could then break the next map.
		if ( !mapDestroyed ) {
			// Before onDetach(): BitmapTileLayer.onDetach() empties the texture
			// pool that the tiles are handed back to here.
			guarded( tileLayer::clearTileMemoryCache );
			if ( tileLayer instanceof VectorTileLayer ) {
				guarded( () -> disposeThemeTextures( ( (VectorTileLayer) tileLayer ).getTheme() ) );
			}
		}
		// Closes the tile source.
		guarded( tileLayer::onDetach );
		disposeDiskCache( tileLayer );
	}

	/** The disk cache is ours, vtm doesn't close it. Safe while loaders still run. */
	private static void disposeDiskCache( @NonNull TileLayer tileLayer ) {
		TileSource tileSource = tileLayer.getTileSource();
		ITileCache tileCache = tileSource != null ? tileSource.tileCache : null;
		if ( tileCache instanceof SizeLimitedTileCache ) {
			( (SizeLimitedTileCache) tileCache ).dispose();
		}
	}

	/**
	 * Frees the GL textures of the theme's area and line patterns, which
	 * {@code IRenderTheme.dispose()} doesn't do. Every layer loads its own theme
	 * instance, so nothing else uses them.
	 */
	@VisibleForTesting
	static void disposeThemeTextures( @Nullable IRenderTheme theme ) {
		if ( !( theme instanceof RenderTheme ) ) {
			return;
		}
		( (RenderTheme) theme ).traverseRules( new Rule.RuleVisitor() {
			@Override
			public void apply( Rule rule ) {
				for ( RenderStyle style : rule.styles ) {
					TextureItem texture = null;
					if ( style instanceof AreaStyle ) {
						texture = ( (AreaStyle) style ).texture;
					} else if ( style instanceof LineStyle ) {
						texture = ( (LineStyle) style ).texture;
					}
					if ( texture != null ) {
						// Styles may share a texture: disposing twice is a no-op.
						texture.dispose();
					}
				}
				super.apply( rule );
			}
		} );
	}

	/** A failing release must not abort the flush: the layer is already off the map. */
	private static void guarded( @NonNull Runnable step ) {
		try {
			step.run();
		} catch ( RuntimeException e ) {
			Log.w( TAG, "Releasing a removed layer failed", e );
		}
	}

	/**
	 * Reorders mapView's layers to match orderedLayers using the minimum number of
	 * remove+add moves. mapView.map().layers() is backed by a CopyOnWriteArrayList
	 * where every add/remove/contains is O(n) — touching only out-of-place layers
	 * keeps this O(n) instead of O(n²) per reorder call.
	 */
	private void reorderMinimalMoves( @NonNull List<Layer> orderedLayers ) {
		int n = orderedLayers.size();
		if ( n == 0 ) {
			return;
		}

		// Snapshot which of the map's current layers are part of the target set.
		Set<Layer> orderedSet = new HashSet<>( orderedLayers );
		List<Layer> trackedCurrent = new ArrayList<>( n );
		int currentSize = mapView.map().layers().size();
		for ( int i = 0; i < currentSize; i++ ) {
			Layer layer = mapView.map().layers().get( i );
			if ( orderedSet.contains( layer ) ) {
				trackedCurrent.add( layer );
			}
		}

		Map<Layer, Integer> posInTrackedCurrent = new HashMap<>();
		for ( int i = 0; i < trackedCurrent.size(); i++ ) {
			posInTrackedCurrent.put( trackedCurrent.get( i ), i );
		}

		// values[i] = where orderedLayers.get(i) currently sits within trackedCurrent.
		// Longest increasing run = layers that don't need to move.
		int[] values = new int[n];
		for ( int i = 0; i < n; i++ ) {
			values[i] = posInTrackedCurrent.get( orderedLayers.get( i ) );
		}

		boolean[] keep = longestIncreasingSubsequenceMask( values );

		Layer afterLayer = null;
		for ( int i = 0; i < n; i++ ) {
			Layer layer = orderedLayers.get( i );
			if ( keep[i] ) {
				afterLayer = layer;
				continue;
			}
			mapView.map().layers().remove( layer );
			int index;
			if ( afterLayer != null ) {
				index = mapView.map().layers().indexOf( afterLayer ) + 1;
			} else {
				// Find the position of the first JS-managed layer
				// so we insert before it, not before vtm-internal
				// layers (GestureLayer, etc.) at index 0.
				index = 0;
				for ( int j = 0; j < mapView.map().layers().size(); j++ ) {
					if ( orderedSet.contains( mapView.map().layers().get( j ) ) ) {
						index = j;
						break;
					}
				}
			}
			mapView.map().layers().add( index, layer );
			afterLayer = layer;
		}
	}

	/**
	 * Standard O(n log n) patience-sorting longest increasing subsequence, returning
	 * which indices of {@code values} belong to one such strictly increasing subsequence.
	 */
	private static boolean[] longestIncreasingSubsequenceMask( int[] values ) {
		int n = values.length;
		int[] tails = new int[n];
		int[] predecessors = new int[n];
		int len = 0;
		for ( int i = 0; i < n; i++ ) {
			int lo = 0, hi = len;
			while ( lo < hi ) {
				int mid = ( lo + hi ) / 2;
				if ( values[tails[mid]] < values[i] ) {
					lo = mid + 1;
				} else {
					hi = mid;
				}
			}
			predecessors[i] = lo > 0 ? tails[lo - 1] : -1;
			tails[lo] = i;
			if ( lo == len ) {
				len++;
			}
		}
		boolean[] keep = new boolean[n];
		int k = len == 0 ? -1 : tails[len - 1];
		while ( k >= 0 ) {
			keep[k] = true;
			k = predecessors[k];
		}
		return keep;
	}
}
