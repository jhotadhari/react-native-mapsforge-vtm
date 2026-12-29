package org.oscim.layers.tile;

/**
 * Stops the loader threads of a tile layer that was removed from the map.
 *
 * <p>Lives in vtm's package because {@code TileLayer.mTileLoader} is protected.
 * {@code TileLayer.onDetach()} alone isn't enough: it signals the threads and
 * closes the tile source at once, while a loader may still be filling a tile.
 */
public final class TileLayerShutdown {

	private TileLayerShutdown() {}

	/** Signals all loader threads to end. Returns immediately. */
	public static void stopLoaders( TileLayer layer ) {
		if ( layer.mTileLoader == null ) {
			return;
		}
		for ( TileLoader loader : layer.mTileLoader ) {
			loader.cancel();
			loader.pause();
			loader.finish();
		}
	}

	/**
	 * Waits until all loader threads ended. Never call it on the UI thread.
	 *
	 * @return false if the timeout elapsed first.
	 */
	public static boolean awaitLoaders( TileLayer layer, long timeoutMs ) throws InterruptedException {
		if ( layer.mTileLoader == null ) {
			return true;
		}
		final long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
		for ( TileLoader loader : layer.mTileLoader ) {
			long remainingMs = ( deadline - System.nanoTime() ) / 1_000_000L;
			loader.join( Math.max( 1, remainingMs ) );
			if ( loader.isAlive() ) {
				return false;
			}
		}
		return true;
	}
}
