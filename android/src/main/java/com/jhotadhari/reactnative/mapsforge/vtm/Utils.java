package com.jhotadhari.reactnative.mapsforge.vtm;

import android.app.Activity;
import android.content.Context;
import android.content.UriPermission;
import android.content.res.Resources;
import android.net.Uri;
import android.util.DisplayMetrics;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;
import androidx.fragment.app.FragmentActivity;

import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactContext;
import com.facebook.react.bridge.ReadableArray;
import com.facebook.react.bridge.ReadableMap;
import com.facebook.react.bridge.ReadableType;
import com.facebook.react.bridge.WritableArray;
import com.facebook.react.bridge.WritableMap;
import com.facebook.react.bridge.WritableNativeArray;
import com.facebook.react.bridge.WritableNativeMap;
import com.jhotadhari.reactnative.mapsforge.vtm.views.MapFragment;
import com.jhotadhari.reactnative.mapsforge.vtm.views.MapsforgeVtmView;

import org.mapsforge.map.android.hills.DemFolderAndroidContent;
import org.mapsforge.map.layer.hills.DemFolder;
import org.mapsforge.map.layer.hills.DemFolderFS;

import org.oscim.android.MapView;
import org.oscim.tiling.ITileCache;

import java.io.File;
import java.lang.reflect.Array;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

public class Utils {
	public static MapFragment getMapFragment( ReactContext reactContext, int nativeNodeHandle ) {
		// Check the explicit registry first — this is populated synchronously
		// by MapsforgeVtmView.createFragment() before the FragmentManager
		// transaction commits, which makes multi-map setups reliable: layer
		// creation on a second map can find its fragment immediately without
		// racing the async commit.
		MapFragment registered = MapsforgeVtmView.getFragment( nativeNodeHandle );
		if ( registered != null ) {
			return registered;
		}
		// Fallback: FragmentManager lookup (backward compat, single-map).
		try {
			FragmentActivity activity = (FragmentActivity) reactContext.getCurrentActivity();
			if ( null == activity ) {
				return null;
			}
			return (MapFragment) activity.getSupportFragmentManager().findFragmentById( (int) nativeNodeHandle );
		} catch(Exception e) {
			return null;
		}
	}

	public static MapView getMapView( ReactContext reactContext, int nativeNodeHandle ) {
		try {
			MapFragment mapFragment = getMapFragment( reactContext, nativeNodeHandle );
			if ( null == mapFragment ) {
				return null;
			}
			return (MapView) mapFragment.getMapView();
		} catch(Exception e) {
			return null;
		}
	}

	/**
	 * This method converts dp unit to equivalent pixels, depending on device density.
	 * Source https://gist.github.com/brandhill/9c947a3e2881dff66bd3
	 *
	 * @param dp A value in dp (density independent pixels) unit. Which we need to convert into pixels
	 * @param context Context to get resources and device specific display metrics
	 * @return A float value to represent px equivalent to dp depending on device density
	 */
	public static float convertDpToPixel(float dp, Context context){
		Resources resources = context.getResources();
		DisplayMetrics metrics = resources.getDisplayMetrics();
		return dp * (metrics.densityDpi / 160f);
	}

	/**
	 * This method converts device specific pixels to density independent pixels.
	 * Source https://gist.github.com/brandhill/9c947a3e2881dff66bd3
	 *
	 * @param px A value in px (pixels) unit. Which we need to convert into db
	 * @param context Context to get resources and device specific display metrics
	 * @return A float value to represent dp equivalent to px value
	 */
	public static float convertPixelsToDp(float px, Context context){
		Resources resources = context.getResources();
		DisplayMetrics metrics = resources.getDisplayMetrics();
		return px / (metrics.densityDpi / 160f);
	}

	public static boolean hasScopedStoragePermission( Context context, String string, boolean checkWritePermission ) {
		// list of all persisted permissions for our app
		List<UriPermission> uriList = context.getContentResolver().getPersistedUriPermissions();
		try {
			// Fake "document" to tree. "document" is first part of path.
			URI jUri = new URI( string );
			String[] pathArray= jUri.getPath().substring(1 ).split( "/" );
			Array.set( pathArray, 0, "tree" );
			String testString = jUri.getScheme() + "://" + jUri.getHost() + "/" + String.join( "/", pathArray );

			for ( UriPermission uriPermission : uriList ) {
				String uriString = URLDecoder.decode( uriPermission.getUri().toString() );
				if ( ( uriString.startsWith( testString ) || testString.startsWith( uriString ) ) && uriPermission.isReadPermission() && ( ! checkWritePermission || uriPermission.isWritePermission() ) ) {
					return true;
				}
			}
		} catch ( URISyntaxException e ) {
			e.printStackTrace();
		}
		return false;
	}

	// Source https://glaforge.dev/posts/2024/01/08/url-slug-or-how-to-remove-accents-in-java/
	public static String slugify( String str ) {
		return Normalizer.normalize( str , Normalizer.Form.NFD)
			.toLowerCase()									// "l'été, où es tu ?"
			.replaceAll("\\p{IsM}+", "")	// "l'ete, ou es tu ?"
			.replaceAll("\\p{IsP}+", " ")	// "l ete  ou es tu  "
			.trim()											// "l ete  ou es tu"
			.replaceAll("\\s+", "-");		// "l-ete-ou-es-tu"
	}

	public static File getCacheDirParent(
		String cacheDirBase,
		ReactApplicationContext context
	) {
		File cacheDirParent = null;
		if (
			cacheDirBase.startsWith( "/" )
			&& cacheDirBase.length() > 1 	// first char is `/`, checks if it's empty after this.
		) {
			File cacheDirBaseFile = new File( cacheDirBase );
			cacheDirParent = cacheDirBaseFile.exists() ? cacheDirBaseFile : null;
		}
		if ( null == cacheDirParent ) {
			cacheDirParent = context.getCacheDir();
		}
		return null == cacheDirParent
			? context.getCacheDir()
			: cacheDirParent;
	}

	/**
	 * Shared by LayerHillshading and LayerMBTilesBitmap, the only two layers that support an
	 * on-disk tile cache. vtm requires the cache to be set on a TileSource before that source is
	 * attached to a TileLayer.
	 *
	 * @param activity      Current Activity, needed by SizeLimitedTileCache's constructor. Null is a real,
	 *                      reachable case (e.g. an Activity recreation/destruction race) -- callers
	 *                      already catch exceptions generically and reject the promise with the
	 *                      message, so this throws rather than silently skipping the cache or NPEing
	 *                      inside SizeLimitedTileCache's own constructor.
	 * @param cacheSize     Cache size in mb. 0 or less disables caching (returns null).
	 * @param cacheDirBase  Empty string is handled by getCacheDirParent.
	 * @param cacheDirChild Empty string falls back to dbname.
	 * @param dbname        Unique name for this cache's contents (e.g. derived from the algorithm/
	 *                      params for hillshading, or the source file for MBTiles).
	 * @return ITileCache to pass to TileSource.setCache(), or null if cacheSize <= 0.
	 */
	public static ITileCache buildTileCache(
		Activity activity,
		ReactApplicationContext reactContext,
		int cacheSize,
		String cacheDirBase,
		String cacheDirChild,
		String dbname
	) {
		if ( cacheSize <= 0 ) {
			Log.i( "SizeLimitedTileCache", "buildTileCache: cacheSize " + cacheSize + " <= 0, no disk cache" );
			return null;
		}
		if ( null == activity ) {
			throw new IllegalStateException( "Unable to set up tile cache: no current Activity" );
		}
		File cacheDirParent = getCacheDirParent( cacheDirBase, reactContext );
		String resolvedCacheDirChild = ! cacheDirChild.isEmpty() ? cacheDirChild : dbname;
		File cacheDirectory = new File( cacheDirParent, resolvedCacheDirChild );
		// Local size-enforcing replacement for vtm's TileCache (whose setCacheSize
		// is a no-op apart from clear-on-0, see upstream discussion #1212).
		ITileCache tileCache = new SizeLimitedTileCache( activity, cacheDirectory.toString(), dbname );
		tileCache.setCacheSize( (long) cacheSize * 1024 * 1024 );
		return tileCache;
	}

	/**
	 * Rejects the given promise with an error. If WritableNativeMap (JNI-backed)
	 * is unavailable (e.g., in test environments), falls back to a simpler reject.
	 */
	public static void promiseReject( Promise promise, String errorMsg ) {
		try {
			WritableMap error = new WritableNativeMap();
			error.putString( "errorMsg", errorMsg != null ? errorMsg : "Unknown error" );
			promise.reject( "error", error );
		} catch ( Throwable t ) {
			// Graceful fallback when WritableNativeMap is unavailable
			// (e.g., in Robolectric tests without native library support).
			promise.reject( "error", errorMsg != null ? errorMsg : "Unknown error" );
		}
	}

	/**
	 * Rejects the given promise with an error derived from a throwable: its
	 * message when present, its class name otherwise — a null message must
	 * never degrade into a misleading generic error.
	 */
	public static void promiseReject( Promise promise, Throwable throwable ) {
		String errorMsg = throwable.getMessage() != null
			? throwable.getMessage()
			: throwable.getClass().getName();
		promiseReject( promise, errorMsg );
	}

	/**
	 * Rejects the given promise when the map view is gone — a teardown
	 * race, not a bug: JS dispatches layer/map commands while the
	 * Activity/map is being destroyed.  Rejects with code
	 * "MAP_VIEW_GONE" so the JS side (reportNativeError) can swallow it
	 * silently instead of spamming console.error / LogBox toasts.
	 */
	public static void promiseRejectMapViewGone( Promise promise ) {
		Log.d( "ReactNative", "Skipping map command: map view not found (teardown)" );
		try {
			WritableMap error = new WritableNativeMap();
			error.putString( "errorMsg", "Unable to find mapView" );
			promise.reject( "MAP_VIEW_GONE", error );
		} catch ( Throwable t ) {
			// Graceful fallback when WritableNativeMap is unavailable.
			promise.reject( "MAP_VIEW_GONE", "Unable to find mapView" );
		}
	}

	/**
	 * Check if the map has an entry for this key that is not null.
	 *
	 * @param args	ReadableMap or WritableMap
	 * @param key	The key to check for
	 * @return boolean
	 */
	public static boolean rMapHasKey( ReadableMap args, String key ) {
		return args.hasKey( key ) && ! args.isNull( key );
	}

	/**
	 * Reads a string-array key (e.g. {@code layerUuids}) into a {@link List},
	 * or null when the key is absent or not an array.
	 */
	@Nullable
	public static List<String> rMapGetStringList( ReadableMap args, String key ) {
		if ( ! rMapHasKey( args, key ) ) {
			return null;
		}
		if ( args.getType( key ) != ReadableType.Array ) {
			// A present-but-non-array value is a JS contract violation — log
			// it rather than silently swallowing the malformed input (which
			// would mask an ordering bug by degrading to append).
			android.util.Log.w( "Utils",
				"rMapGetStringList: key '" + key + "' is not an array" );
			return null;
		}
		ReadableArray array = args.getArray( key );
		List<String> list = new ArrayList<>( array.size() );
		for ( int i = 0; i < array.size(); i++ ) {
			list.add( array.getString( i ) );
		}
		return list;
	}

	/**
	 * Copies a {@link List} of strings into a fresh {@link WritableArray}.
	 * A null list yields an empty array (defensive — callers pass a list that
	 * is only non-null when the key was present, but never assume).
	 */
	public static WritableArray stringListToWritableArray( @Nullable List<String> list ) {
		WritableArray array = new WritableNativeArray();
		if ( list != null ) {
			for ( String value : list ) {
				array.pushString( value );
			}
		}
		return array;
	}

	/**
	 * Build a geojson style `Position`, ie `[ lng, lat, alt? ]`.
	 *
	 * @param lng	Longitude
	 * @param lat	Latitude
	 * @param alt	Altitude. Omitted from the array when null.
	 * @return WritableArray
	 */
	public static WritableArray positionToWritableArray( double lng, double lat, Double alt ) {
		WritableArray position = Arguments.createArray();
		position.pushDouble( lng );
		position.pushDouble( lat );
		if ( null != alt ) {
			position.pushDouble( alt );
		}
		return position;
	}

	public static double lngFromPosition( ReadableArray position ) {
		return position.getDouble( 0 );
	}

	public static double latFromPosition( ReadableArray position ) {
		return position.getDouble( 1 );
	}

	@Nullable
	public static Double altFromPosition( ReadableArray position ) {
		return position.size() > 2 ? position.getDouble( 2 ) : null;
	}

	/**
	 * Constructs a DemFolder from a path string. Handles both absolute filesystem
	 * paths ({@code /sdcard/...}) and Android content URIs ({@code content://...}).
	 *
	 * Shared by MapContainer (altitude queries) and LayerHillshading (visual shading).
	 *
	 * @return the DemFolder, or {@code null} if the path is invalid, doesn't exist,
	 *         or lacks read permissions.
	 */
	@Nullable
	public static DemFolder buildDemFolder( String hgtDirPath, Context context ) {
		if ( hgtDirPath == null || hgtDirPath.isEmpty() ) {
			return null;
		}
		if ( hgtDirPath.startsWith( "content://" ) ) {
			Uri uri = Uri.parse( hgtDirPath );
			DocumentFile dir = DocumentFile.fromSingleUri( context, uri );
			if ( dir != null && dir.exists() && dir.isDirectory() ) {
				if ( hasScopedStoragePermission( context, hgtDirPath, false ) ) {
					return new DemFolderAndroidContent( uri, context, context.getContentResolver() );
				}
			}
			return null;
		}
		if ( hgtDirPath.startsWith( "/" ) ) {
			File demFolderFile = new File( hgtDirPath );
			if ( demFolderFile.exists() && demFolderFile.isDirectory() && demFolderFile.canRead() ) {
				return new DemFolderFS( demFolderFile );
			}
			return null;
		}
		return null;
	}

}
