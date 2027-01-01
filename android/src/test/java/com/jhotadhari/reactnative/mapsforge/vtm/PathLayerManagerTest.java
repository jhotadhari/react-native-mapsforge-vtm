package com.jhotadhari.reactnative.mapsforge.vtm;

import android.content.ContentResolver;
import android.os.Looper;

import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.ReadableArray;
import com.facebook.react.bridge.ReadableMap;
import com.facebook.react.bridge.ReadableType;
import com.facebook.react.bridge.WritableArray;
import com.facebook.react.bridge.WritableMap;
import com.jhotadhari.reactnative.mapsforge.vtm.layer.LayerManager;
import com.jhotadhari.reactnative.mapsforge.vtm.layer.VectorLayer;
import com.jhotadhari.reactnative.mapsforge.vtm.views.MapFragment;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.locationtech.jts.geom.Coordinate;
import org.oscim.android.MapView;
import org.oscim.core.Box;
import org.oscim.core.GeoPoint;
import org.oscim.layers.Layer;
import org.oscim.layers.vector.geometries.Drawable;
import org.oscim.layers.vector.geometries.LineDrawable;
import org.oscim.layers.vector.geometries.Style;
import org.oscim.map.Layers;
import org.oscim.map.Map;
import org.oscim.map.ViewController;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.MockedStatic;

/**
 * Robolectric unit tests for {@link PathLayerManager}.
 *
 * <p>Injects a mock {@link VectorLayer} via reflection as the shared layer,
 * avoiding vtm's GL/Android dependencies, while exercising the real
 * {@code createEntry}, {@code removeEntryFromLayer}, and {@code updateEntry}
 * code paths.
 *
 * <p>Uses Mockito mocks for all React Native bridge types ({@link ReadableArray},
 * {@link ReadableMap}) to avoid the native library loading that
 * {@code Arguments.createArray()} / {@code WritableNativeMap} require.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class PathLayerManagerTest {

    private static MockedStatic<Arguments> argumentsMock;
    private static WritableMap mockWritableMap;

    @BeforeClass
    public static void setUpClass() {
        // Mock Arguments.createArray/createMap so batch methods can build
        // responses without native library loading in Robolectric.
        argumentsMock = mockStatic(Arguments.class);
        WritableArray mockArray = mock(WritableArray.class);
        mockWritableMap = mock(WritableMap.class);
        when(Arguments.createArray()).thenReturn(mockArray);
        when(Arguments.createMap()).thenReturn(mockWritableMap);
    }

    @AfterClass
    public static void tearDownClass() {
        if (argumentsMock != null) {
            argumentsMock.close();
        }
    }

    private static int handleCounter = 400000;

    private int handle;
    private MapView mockMapView;
    private Map mockMap;
    private ViewController mockViewport;
    private List<Layer> backingList;
    private VectorLayer mockVectorLayer;
    private final List<Drawable> addedDrawables = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        handle = handleCounter++;
        addedDrawables.clear();

        mockMap = mock(Map.class);
        mockMapView = mock(MapView.class);
        mockViewport = mock(ViewController.class);
        when(mockMapView.map()).thenReturn(mockMap);
        when(mockMap.viewport()).thenReturn(mockViewport);

        // Default viewport: world-wide box, Berlin center.
        Box worldBox = new Box(-180, -90, 180, 90);
        when(mockViewport.getBBox(any(), anyInt())).thenReturn(worldBox);
        GeoPoint berlin = new GeoPoint(52.520, 13.405);
        when(mockViewport.fromScreenPoint(anyFloat(), anyFloat())).thenReturn(berlin);

        backingList = new ArrayList<>();
        Layers mockLayers = mock(Layers.class);
        when(mockMap.layers()).thenReturn(mockLayers);

        when(mockLayers.size()).thenAnswer(inv -> backingList.size());
        when(mockLayers.get(anyInt())).thenAnswer(inv -> backingList.get((int) inv.getArgument(0)));
        doAnswer(inv -> {
            backingList.add((int) inv.getArgument(0), (Layer) inv.getArgument(1));
            return null;
        }).when(mockLayers).add(anyInt(), any(Layer.class));
        doAnswer(inv -> backingList.remove(inv.getArgument(0)))
                .when(mockLayers).remove(anyInt());
        when(mockLayers.contains(any())).thenAnswer(inv -> backingList.contains(inv.getArgument(0)));

        doNothing().when(mockMap).updateMap();
        doNothing().when(mockMap).updateMap(false);

        // Create a mock VectorLayer that tracks added/removed drawables.
        mockVectorLayer = mock(VectorLayer.class);
        doAnswer(inv -> {
            addedDrawables.add(inv.getArgument(0));
            return null;
        }).when(mockVectorLayer).add(any(Drawable.class));
        doAnswer(inv -> {
            addedDrawables.remove(inv.getArgument(0));
            return null;
        }).when(mockVectorLayer).remove(any(Drawable.class));
        doNothing().when(mockVectorLayer).update();
    }

    @After
    public void tearDown() {
        LayerManager.removeAll(handle);
        MapMutationQueue.remove(handle);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /**
     * Inject the mock VectorLayer as the shared layer in PathLayerManager,
     * so {@code ensureSharedLayer()} returns immediately without going
     * through {@code MapMutationQueue.enqueueAddLayer} + the UI-thread
     * {@code future.get()} deadlock.
     */
    private PathLayerManager createManagerWithFakeLayer() throws Exception {
        return createManagerWithFakeLayer(PathLayerManager.DEFAULT_FRAGMENT_UUID);
    }

    /**
     * Same as {@link #createManagerWithFakeLayer()}, but injects the mock
     * layer under an arbitrary fragment uuid (e.g. a type-run key).
     */
    private PathLayerManager createManagerWithFakeLayer(String fragmentUuid) throws Exception {
        PathLayerManager mgr = PathLayerManager.get(handle, mockMapView);
        Field f = LayerManager.class.getDeclaredField("sharedLayerFragments");
        f.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<String, Layer> fragments = (java.util.Map<String, Layer>) f.get(mgr);
        fragments.put(fragmentUuid, mockVectorLayer);
        return mgr;
    }

    /**
     * Reads the manager's sharedLayerFragments map via reflection.
     */
    private java.util.Map<String, Layer> getSharedLayerFragments(PathLayerManager mgr) throws Exception {
        Field f = LayerManager.class.getDeclaredField("sharedLayerFragments");
        f.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<String, Layer> fragments = (java.util.Map<String, Layer>) f.get(mgr);
        return fragments;
    }

    /**
     * Creates a {@link ReadableArray} mock representing an array of
     * {@code [lng, lat]} position arrays, without relying on React Native's
     * {@code Arguments.createArray()} (which requires native library loading).
     */
    private ReadableArray mockCoordinateArray(double[][] coords) {
        ReadableArray coordsArray = mock(ReadableArray.class);
        when(coordsArray.size()).thenReturn(coords.length);
        for (int i = 0; i < coords.length; i++) {
            ReadableArray point = mock(ReadableArray.class);
            when(point.getDouble(0)).thenReturn(coords[i][0]);
            when(point.getDouble(1)).thenReturn(coords[i][1]);
            when(point.size()).thenReturn(coords[i].length);
            if (coords[i].length > 2) {
                when(point.getDouble(2)).thenReturn(coords[i][2]);
            }
            when(coordsArray.getType(i)).thenReturn(ReadableType.Array);
            when(coordsArray.getArray(i)).thenReturn(point);
        }
        return coordsArray;
    }

    /**
     * Returns a {@link ReadableMap} mock that provides the given coordinate
     * array under the {@code "coordinates"} key, fit for creating a path.
     */
    private ReadableMap mockCoordParams(double[][] coords) {
        ReadableMap params = mock(ReadableMap.class);
        when(params.hasKey("coordinates")).thenReturn(true);
        when(params.isNull("coordinates")).thenReturn(false);
        ReadableArray array = mockCoordinateArray(coords);
        when(params.getArray("coordinates")).thenReturn(array);
        return params;
    }

    /**
     * Configures the mock params for mandatory-leaf keys so that
     * {@code createEntry()} picks up defaults for everything else.
     */
    private void configureDefaultParamBehavior(ReadableMap params) {
        when(params.hasKey("positionIndex")).thenReturn(false);
        when(params.hasKey("supportsGestures")).thenReturn(false);
        when(params.hasKey("gestureScreenDistance")).thenReturn(false);
        when(params.hasKey("paint")).thenReturn(false);
        when(params.hasKey("responseInclude")).thenReturn(false);
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @Test
    public void getCreatesNewInstance() {
        assertNull("getInstance must be null before get",
                PathLayerManager.getInstance(handle));
        PathLayerManager mgr = PathLayerManager.get(handle, mockMapView);
        assertNotNull("get must return non-null manager", mgr);
        assertEquals("getInstance must return same manager after get",
                mgr, PathLayerManager.getInstance(handle));
    }

    @Test
    public void getReturnsSameInstance() {
        PathLayerManager a = PathLayerManager.get(handle, mockMapView);
        PathLayerManager b = PathLayerManager.get(handle, mockMapView);
        assertEquals("Two get() calls must return the same instance", a, b);
    }

    // ------------------------------------------------------------------
    // Create entry
    // ------------------------------------------------------------------

    @Test
    public void createEntry_createsPathEntryWithDrawables() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coords = {{13.4, 52.5}, {13.5, 52.6}, {13.6, 52.7}};
        ReadableMap params = mockCoordParams(coords);
        configureDefaultParamBehavior(params);

        String entryUuid = "path-entry-1";
        LayerManager.CreateResult<PathLayerManager.PathEntry> result =
                mgr.create(entryUuid, PathLayerManager.DEFAULT_FRAGMENT_UUID, params, mf, cr, rctx);

        assertNotNull("CreateResult must not be null", result);
        assertNotNull("PathEntry must not be null", result.entry);

        PathLayerManager.PathEntry entry = result.entry;
        assertEquals("entryUuid must match", entryUuid, entry.pathUuid);
        // 3 coords in, 3 coords out
        assertEquals("jtsCoordinates length must equal input", 3, entry.jtsCoordinates.length);
        assertEquals("a short line is one drawable", 1, entry.drawables.size());
        assertEquals("added to the shared layer", 1, addedDrawables.size());

        // Entry must be registered in the manager.
        assertNotNull("entries must contain the new entry",
                mgr.getEntries().get(entryUuid));
    }

    @Test
    public void createEntry_appendsRegardlessOfPositionIndex() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coords = {{13.4, 52.5}, {13.5, 52.6}};
        ReadableMap params = mockCoordParams(coords);
        configureDefaultParamBehavior(params);
        // A legacy JS caller still sending positionIndex — it must be ignored:
        // new entries always append (APPEND_PRIORITY); applyEntryPriorities
        // owns within-fragment order.
        when(params.hasKey("positionIndex")).thenReturn(true);
        when(params.getInt("positionIndex")).thenReturn(5);

        LayerManager.CreateResult<PathLayerManager.PathEntry> result =
                mgr.create("path-appends", PathLayerManager.DEFAULT_FRAGMENT_UUID,
                        params, mf, cr, rctx);

        assertEquals("create-time positionIndex must be ignored",
                Integer.MAX_VALUE, result.entry.positionIndex);
    }

    @Test(expected = IllegalArgumentException.class)
    public void createEntry_missingCoordinates_throws() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        ReadableMap params = mock(ReadableMap.class);
        configureDefaultParamBehavior(params);
        // No "coordinates" key -> the method should throw.
        when(params.hasKey("coordinates")).thenReturn(false);

        mgr.create("bad-entry", PathLayerManager.DEFAULT_FRAGMENT_UUID, params, mf, cr, rctx);
    }

    @Test(expected = IllegalArgumentException.class)
    public void createEntry_emptyCoordinates_throws() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        ReadableMap params = mock(ReadableMap.class);
        configureDefaultParamBehavior(params);
        when(params.hasKey("coordinates")).thenReturn(true);
        when(params.isNull("coordinates")).thenReturn(false);
        // Empty array (size=0).
        ReadableArray empty = mock(ReadableArray.class);
        when(empty.size()).thenReturn(0);
        when(params.getArray("coordinates")).thenReturn(empty);

        mgr.create("empty-entry", PathLayerManager.DEFAULT_FRAGMENT_UUID, params, mf, cr, rctx);
    }

    @Test
    public void createEntry_withPaintParams() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coords = { {13.4, 52.5}, {13.5, 52.6} };
        ReadableMap params = mockCoordParams(coords);
        configureDefaultParamBehavior(params);

        // Build a style map mock instead of a WritableNativeMap.
        ReadableMap styleMap = mock(ReadableMap.class);
        when(styleMap.hasKey("strokeWidth")).thenReturn(true);
        when(styleMap.isNull("strokeWidth")).thenReturn(false);
        when(styleMap.getDouble("strokeWidth")).thenReturn(8.0);
        when(styleMap.hasKey("strokeColor")).thenReturn(true);
        when(styleMap.isNull("strokeColor")).thenReturn(false);
        when(styleMap.getString("strokeColor")).thenReturn("#00ff00");
        when(styleMap.hasKey("fillColor")).thenReturn(true);
        when(styleMap.isNull("fillColor")).thenReturn(false);
        when(styleMap.getString("fillColor")).thenReturn("#ff0000");
        when(styleMap.hasKey("fillAlpha")).thenReturn(true);
        when(styleMap.isNull("fillAlpha")).thenReturn(false);
        when(styleMap.getDouble("fillAlpha")).thenReturn(0.5);
        when(styleMap.hasKey("buffer")).thenReturn(true);
        when(styleMap.isNull("buffer")).thenReturn(false);
        when(styleMap.getDouble("buffer")).thenReturn(2.0);
        when(styleMap.hasKey("scalingZoomLevel")).thenReturn(true);
        when(styleMap.isNull("scalingZoomLevel")).thenReturn(false);
        when(styleMap.getInt("scalingZoomLevel")).thenReturn(14);

        when(params.hasKey("paint")).thenReturn(true);
        when(params.isNull("paint")).thenReturn(false);
        when(params.getMap("paint")).thenReturn(styleMap);

        String entryUuid = "path-styled";
        mgr.create(entryUuid, PathLayerManager.DEFAULT_FRAGMENT_UUID, params, mf, cr, rctx);

        PathLayerManager.PathEntry entry = mgr.getEntries().get(entryUuid);
        assertNotNull("Entry must exist after create", entry);
        assertEquals("One drawable", 1, entry.drawables.size());
        // It was added to the mock layer.
        assertEquals("One drawable added to vector layer", 1, addedDrawables.size());
    }

    // ------------------------------------------------------------------
    // Remove entry
    // ------------------------------------------------------------------

    @Test
    public void removeEntry_removesDrawablesAndClearsEntry() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coords = {{13.4, 52.5}, {13.5, 52.6}, {13.6, 52.7}};
        ReadableMap params = mockCoordParams(coords);
        configureDefaultParamBehavior(params);

        String entryUuid = "path-to-remove";
        mgr.create(entryUuid, PathLayerManager.DEFAULT_FRAGMENT_UUID, params, mf, cr, rctx);

        // Sanity: entry and drawables exist.
        assertEquals(1, mgr.getEntries().size());
        assertEquals(1, addedDrawables.size());

        mgr.remove(entryUuid);

        // Entry removed from manager.
        assertNull("Entry must be removed from entries",
                mgr.getEntries().get(entryUuid));
        // Drawables removed from the mock layer.
        assertTrue("All drawables must be removed from vector layer",
                addedDrawables.isEmpty());
    }

    @Test
    public void removeEntry_nonexistentUuid_noOp() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        // Should not throw.
        mgr.remove("nonexistent-uuid");
    }

    // ------------------------------------------------------------------
    // Multi-entry management
    // ------------------------------------------------------------------

    @Test
    public void multipleEntries_eachCreatesItsOwnDrawables() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coordsA = {{13.4, 52.5}, {13.5, 52.6}};
        ReadableMap paramsA = mockCoordParams(coordsA);
        configureDefaultParamBehavior(paramsA);
        mgr.create("path-a", PathLayerManager.DEFAULT_FRAGMENT_UUID, paramsA, mf, cr, rctx);

        double[][] coordsB = {{13.6, 52.7}, {13.7, 52.8}, {13.8, 52.9}};
        ReadableMap paramsB = mockCoordParams(coordsB);
        configureDefaultParamBehavior(paramsB);
        mgr.create("path-b", PathLayerManager.DEFAULT_FRAGMENT_UUID, paramsB, mf, cr, rctx);

        assertEquals("Two path entries must be registered",
                2, mgr.getEntries().size());
        assertEquals("One drawable per path",
                2, addedDrawables.size());

        // Remove path A — only its drawable goes away.
        mgr.remove("path-a");
        assertEquals("After removing path-a, one drawable remains",
                1, addedDrawables.size());
        assertEquals("Only path-b remains in entries",
                1, mgr.getEntries().size());
        assertNotNull(mgr.getEntries().get("path-b"));
    }

    @Test
    public void multipleEntries_independentRemoval() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coords = {{13.4, 52.5}, {13.5, 52.6}};
        ReadableMap params = mockCoordParams(coords);
        configureDefaultParamBehavior(params);

        mgr.create("path-1", PathLayerManager.DEFAULT_FRAGMENT_UUID, params, mf, cr, rctx);
        mgr.create("path-2", PathLayerManager.DEFAULT_FRAGMENT_UUID, params, mf, cr, rctx);
        mgr.create("path-3", PathLayerManager.DEFAULT_FRAGMENT_UUID, params, mf, cr, rctx);

        assertEquals(3, mgr.getEntries().size());

        // Remove middle entry.
        mgr.remove("path-2");
        assertEquals(2, mgr.getEntries().size());
        assertNull(mgr.getEntries().get("path-2"));
        assertNotNull(mgr.getEntries().get("path-1"));
        assertNotNull(mgr.getEntries().get("path-3"));
    }

    // ------------------------------------------------------------------
    // Constants
    // ------------------------------------------------------------------

    @Test
    public void nameConstant_isCorrect() {
        assertEquals("paths", PathLayerManager.NAME);
    }

    // ------------------------------------------------------------------
    // Utility methods
    // ------------------------------------------------------------------

    @Test
    public void updateSupportsGestures_updatesEntry() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();

        PathLayerManager.PathEntry entry = new PathLayerManager.PathEntry(
                "test-uuid", PathLayerManager.DEFAULT_FRAGMENT_UUID, 0,
                new org.locationtech.jts.geom.Coordinate[]{}, false, 30f);
        mgr.getEntries().put("test-uuid", entry);

        assertEquals("supportsGestures must start as false",
                false, entry.supportsGestures);

        mgr.updateSupportsGestures("test-uuid", true);
        assertEquals("supportsGestures must be updated to true",
                true, entry.supportsGestures);
    }

    @Test
    public void updateSupportsGestures_nonexistentUuid_noOp() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        // Should not throw.
        mgr.updateSupportsGestures("nonexistent", false);
    }

    @Test
    public void updateGestureScreenDistance_updatesEntry() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();

        PathLayerManager.PathEntry entry = new PathLayerManager.PathEntry(
                "test-uuid", PathLayerManager.DEFAULT_FRAGMENT_UUID, 0,
                new org.locationtech.jts.geom.Coordinate[]{}, false, 30f);
        mgr.getEntries().put("test-uuid", entry);

        assertEquals("gestureScreenDistance must start as 30f",
                30f, entry.gestureScreenDistance, 0.001);

        mgr.updateGestureScreenDistance("test-uuid", 50f);
        assertEquals("gestureScreenDistance must be updated to 50f",
                50f, entry.gestureScreenDistance, 0.001);
    }

    @Test
    public void updateGestureScreenDistance_nonexistentUuid_noOp() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        // Should not throw.
        mgr.updateGestureScreenDistance("nonexistent", 100f);
    }

    // ------------------------------------------------------------------
    // applyEntryPriorities
    // ------------------------------------------------------------------

    @Test
    public void applyEntryPriorities_updatesEntryAndDrawablePriorities() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coords = {{13.4, 52.5}, {13.5, 52.6}};
        ReadableMap paramsA = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsA);
        mgr.create("path-a", PathLayerManager.DEFAULT_FRAGMENT_UUID, paramsA, mf, cr, rctx);

        ReadableMap paramsB = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsB);
        mgr.create("path-b", PathLayerManager.DEFAULT_FRAGMENT_UUID, paramsB, mf, cr, rctx);

        ReadableMap assignmentA = mock(ReadableMap.class);
        when(assignmentA.getString("uuid")).thenReturn("path-a");
        when(assignmentA.getInt("priority")).thenReturn(100);
        ReadableMap assignmentB = mock(ReadableMap.class);
        when(assignmentB.getString("uuid")).thenReturn("path-b");
        when(assignmentB.getInt("priority")).thenReturn(200);
        ReadableArray assignments = mock(ReadableArray.class);
        when(assignments.size()).thenReturn(2);
        when(assignments.getMap(0)).thenReturn(assignmentA);
        when(assignments.getMap(1)).thenReturn(assignmentB);

        clearInvocations(mockVectorLayer);
        mgr.applyEntryPriorities(PathLayerManager.DEFAULT_FRAGMENT_UUID, assignments);
        // Otherwise the new order only shows once the map moves.
        verify(mockVectorLayer).update();

        PathLayerManager.PathEntry entryA = mgr.getEntries().get("path-a");
        PathLayerManager.PathEntry entryB = mgr.getEntries().get("path-b");
        assertEquals(100, entryA.positionIndex);
        assertEquals(200, entryB.positionIndex);
        assertEquals("Entry A drawable priority must be updated",
                100, entryA.drawables.get(0).getPriority());
        assertEquals("Entry B drawable priority must be updated",
                200, entryB.drawables.get(0).getPriority());
    }

    @Test
    public void applyEntryPriorities_unknownFragmentIsNoOp() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ReadableArray assignments = mock(ReadableArray.class);
        when(assignments.size()).thenReturn(0);
        // Should not throw (ZOMBIE path logs a warning), and must return
        // false so the JS presenter rejects and re-sends later.
        assertFalse(mgr.applyEntryPriorities("unknown-fragment", assignments));
    }

    // ------------------------------------------------------------------
    // Batch create / remove
    // ------------------------------------------------------------------

    @Test
    public void createPaths_createsEntriesInOneBatch() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coords = {{13.4, 52.5}, {13.5, 52.6}};
        ReadableMap paramsA = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsA);
        ReadableMap paramsB = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsB);

        ReadableArray paths = mock(ReadableArray.class);
        when(paths.size()).thenReturn(2);
        when(paths.getMap(0)).thenReturn(paramsA);
        when(paths.getMap(1)).thenReturn(paramsB);

        ReadableMap defaultResponseInclude = mock(ReadableMap.class);
        when(defaultResponseInclude.getInt(anyString())).thenReturn(0);

        WritableMap response = mgr.createPaths(paths, mf, cr, rctx, defaultResponseInclude);

        assertEquals("Two path entries must be registered",
                2, mgr.getEntries().size());
        assertEquals("One drawable per 2-coordinate path",
                2, addedDrawables.size());
    }

    /**
     * The type-run collapse contract: all members of one run share the SAME
     * fragment uuid (scene-authoritative, e.g. "run:layer_0"), so the native
     * side must keep them in ONE shared layer — one fragment, N drawables.
     */
    @Test
    public void createPaths_sameFragmentUuid_collapsesToOneFragment() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer("run:layer_0");
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coords = {{13.4, 52.5}, {13.5, 52.6}};
        ReadableMap paramsA = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsA);
        when(paramsA.hasKey("fragmentUuid")).thenReturn(true);
        when(paramsA.getString("fragmentUuid")).thenReturn("run:layer_0");
        ReadableMap paramsB = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsB);
        when(paramsB.hasKey("fragmentUuid")).thenReturn(true);
        when(paramsB.getString("fragmentUuid")).thenReturn("run:layer_0");

        ReadableArray paths = mock(ReadableArray.class);
        when(paths.size()).thenReturn(2);
        when(paths.getMap(0)).thenReturn(paramsA);
        when(paths.getMap(1)).thenReturn(paramsB);

        ReadableMap defaultResponseInclude = mock(ReadableMap.class);
        when(defaultResponseInclude.getInt(anyString())).thenReturn(0);

        mgr.createPaths(paths, mf, cr, rctx, defaultResponseInclude);

        assertEquals("Two path entries must be registered",
                2, mgr.getEntries().size());
        assertEquals("Both entries' drawables must live in the ONE shared layer",
                2, addedDrawables.size());
        assertEquals("One shared fragment must host the whole run",
                1, getSharedLayerFragments(mgr).size());
    }

    /**
     * #19: gesture-support sync is hoisted — one setSupportsGestures call
     * per batch, not one per item.
     */
    @Test
    public void createPaths_syncsGestureSupportOncePerBatch() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coords = {{13.4, 52.5}, {13.5, 52.6}};
        ReadableMap paramsA = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsA);
        ReadableMap paramsB = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsB);
        ReadableMap paramsC = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsC);

        ReadableArray paths = mock(ReadableArray.class);
        when(paths.size()).thenReturn(3);
        when(paths.getMap(0)).thenReturn(paramsA);
        when(paths.getMap(1)).thenReturn(paramsB);
        when(paths.getMap(2)).thenReturn(paramsC);

        ReadableMap defaultResponseInclude = mock(ReadableMap.class);
        when(defaultResponseInclude.getInt(anyString())).thenReturn(0);

        mgr.createPaths(paths, mf, cr, rctx, defaultResponseInclude);

        assertEquals(3, mgr.getEntries().size());
        verify(mockVectorLayer, times(1)).setSupportsGestures(anyBoolean());
    }

    /**
     * #19: remove batch also syncs gesture support once. A third path stays,
     * so the fragment layer survives the batch: removing the last entry prunes
     * the fragment, and then there is no layer left to sync.
     */
    @Test
    public void removePaths_syncsGestureSupportOncePerBatch() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coords = {{13.4, 52.5}, {13.5, 52.6}};
        ReadableMap paramsA = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsA);
        mgr.create("path-a", PathLayerManager.DEFAULT_FRAGMENT_UUID, paramsA, mf, cr, rctx);
        ReadableMap paramsB = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsB);
        mgr.create("path-b", PathLayerManager.DEFAULT_FRAGMENT_UUID, paramsB, mf, cr, rctx);
        ReadableMap paramsC = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsC);
        mgr.create("path-c", PathLayerManager.DEFAULT_FRAGMENT_UUID, paramsC, mf, cr, rctx);
        // Individual creates each synced once — reset before the batch.
        clearInvocations(mockVectorLayer);

        ReadableArray uuids = mock(ReadableArray.class);
        when(uuids.size()).thenReturn(2);
        when(uuids.getString(0)).thenReturn("path-a");
        when(uuids.getString(1)).thenReturn("path-b");

        mgr.removePaths(uuids);

        assertEquals(1, mgr.getEntries().size());
        verify(mockVectorLayer, times(1)).setSupportsGestures(anyBoolean());
    }

    /**
     * #14: a fragment ensure failure (map torn down mid-request) must not
     * reject the whole batch — nothing is created and the affected items
     * report per-item errors.
     */
    @Test
    public void createPaths_fragmentEnsureFailure_producesPerItemErrors() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer(); // fake at __vtm_shared_path__0
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coords = {{13.4, 52.5}, {13.5, 52.6}};
        ReadableMap paramsA = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsA);
        // A fragment with no injected fake layer → ensureSharedLayer goes
        // through MapMutationQueue, which we mock as already torn down.
        when(paramsA.hasKey("fragmentUuid")).thenReturn(true);
        when(paramsA.getString("fragmentUuid")).thenReturn("run:gone");

        ReadableArray paths = mock(ReadableArray.class);
        when(paths.size()).thenReturn(1);
        when(paths.getMap(0)).thenReturn(paramsA);

        ReadableMap defaultResponseInclude = mock(ReadableMap.class);
        when(defaultResponseInclude.getInt(anyString())).thenReturn(0);

        try (MockedStatic<MapMutationQueue> queueMock = mockStatic(MapMutationQueue.class)) {
            MapMutationQueue mockQueue = mock(MapMutationQueue.class);
            CompletableFuture<String> failed = new CompletableFuture<>();
            failed.completeExceptionally(new RuntimeException("map torn down"));
            when(mockQueue.enqueueAddLayer(any(), any(), any())).thenReturn(failed);
            queueMock.when(() -> MapMutationQueue.get(anyInt(), any()))
                    .thenReturn(mockQueue);

            // Distinct mocks for the per-item result vs the top-level response,
            // so the assertion can verify the error lands on the item, not the
            // response (the shared setUpClass stub can't distinguish them).
            WritableMap resultItemMap = mock(WritableMap.class);
            WritableMap responseMap = mock(WritableMap.class);
            when(Arguments.createMap()).thenReturn(resultItemMap, responseMap);
            try {
                // Must not throw — the batch resolves with per-item errors.
                WritableMap response = mgr.createPaths(paths, mf, cr, rctx, defaultResponseInclude);

                assertEquals("No entries may be created when the fragment failed",
                        0, mgr.getEntries().size());

                // The per-item error goes on the result item; the top-level
                // response only carries the results array (never a "error"
                // string — that would violate the per-item contract).
                verify(resultItemMap).putString(eq("error"), anyString());
                verify(responseMap).putArray(eq("results"), any());
            } finally {
                when(Arguments.createMap()).thenReturn(mockWritableMap);
            }
        }
    }

    @Test
    public void createPaths_capturesPerItemErrors() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        // First item valid, second missing coordinates.
        double[][] coords = {{13.4, 52.5}, {13.5, 52.6}};
        ReadableMap paramsA = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsA);
        ReadableMap paramsB = mock(ReadableMap.class);
        configureDefaultParamBehavior(paramsB);
        when(paramsB.hasKey("coordinates")).thenReturn(false);

        ReadableArray paths = mock(ReadableArray.class);
        when(paths.size()).thenReturn(2);
        when(paths.getMap(0)).thenReturn(paramsA);
        when(paths.getMap(1)).thenReturn(paramsB);

        ReadableMap defaultResponseInclude = mock(ReadableMap.class);
        when(defaultResponseInclude.getInt(anyString())).thenReturn(0);

        mgr.createPaths(paths, mf, cr, rctx, defaultResponseInclude);

        // Only the valid item registered.
        assertEquals(1, mgr.getEntries().size());
        assertEquals(1, addedDrawables.size());
    }

    @Test
    public void removePaths_removesEntriesInOneBatch() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        ContentResolver cr = mock(ContentResolver.class);
        ReactApplicationContext rctx = mock(ReactApplicationContext.class);
        MapFragment mf = mock(MapFragment.class);

        double[][] coords = {{13.4, 52.5}, {13.5, 52.6}};
        ReadableMap paramsA = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsA);
        mgr.create("path-a", PathLayerManager.DEFAULT_FRAGMENT_UUID, paramsA, mf, cr, rctx);
        ReadableMap paramsB = mockCoordParams(coords);
        configureDefaultParamBehavior(paramsB);
        mgr.create("path-b", PathLayerManager.DEFAULT_FRAGMENT_UUID, paramsB, mf, cr, rctx);
        assertEquals(2, mgr.getEntries().size());

        ReadableArray uuids = mock(ReadableArray.class);
        when(uuids.size()).thenReturn(2);
        when(uuids.getString(0)).thenReturn("path-a");
        when(uuids.getString(1)).thenReturn("path-b");

        mgr.removePaths(uuids);

        assertEquals("All entries must be removed", 0, mgr.getEntries().size());
        assertTrue("All drawables must be removed", addedDrawables.isEmpty());
    }

    // ------------------------------------------------------------------
    // Chunks, updates and shared styles
    // ------------------------------------------------------------------

    /** A zigzag line, no two neighbouring points are equal. */
    private static double[][] line(int points) {
        double[][] coords = new double[points][];
        for (int i = 0; i < points; i++) {
            coords[i] = new double[]{13 + i * 0.001, 52 + (i % 2) * 0.001};
        }
        return coords;
    }

    private ReadableMap pathParams(double[][] coords, ReadableMap paint) {
        ReadableMap params = mockCoordParams(coords);
        configureDefaultParamBehavior(params);
        if (paint != null) {
            when(params.hasKey("paint")).thenReturn(true);
            when(params.getMap("paint")).thenReturn(paint);
        }
        return params;
    }

    private ReadableMap paint(String strokeColor) {
        ReadableMap paint = mock(ReadableMap.class);
        when(paint.hasKey("strokeColor")).thenReturn(true);
        when(paint.getString("strokeColor")).thenReturn(strokeColor);
        return paint;
    }

    private ReadableMap stipplePaint() {
        ReadableMap paint = paint("#ff0000");
        when(paint.hasKey("stipple")).thenReturn(true);
        when(paint.getInt("stipple")).thenReturn(20);
        return paint;
    }

    /** One point in the middle of the screen, at {@code index} of the line. */
    private void addScreenPoint(ReadableMap params, int index) {
        ReadableMap point = mock(ReadableMap.class);
        when(point.hasKey("index")).thenReturn(true);
        when(point.getInt("index")).thenReturn(index);
        when(point.getDouble("x")).thenReturn(0.5);
        when(point.getDouble("y")).thenReturn(0.5);
        ReadableArray points = mock(ReadableArray.class);
        when(points.size()).thenReturn(1);
        when(points.getMap(0)).thenReturn(point);
        when(params.hasKey("screenPoints")).thenReturn(true);
        when(params.getArray("screenPoints")).thenReturn(points);
    }

    private void clearScreenPoints(ReadableMap params) {
        ReadableArray none = mock(ReadableArray.class);
        when(params.hasKey("screenPoints")).thenReturn(true);
        when(params.getArray("screenPoints")).thenReturn(none);
    }

    private PathLayerManager.PathEntry createPath(PathLayerManager mgr, String uuid, ReadableMap params) throws Exception {
        return mgr.create(uuid, PathLayerManager.DEFAULT_FRAGMENT_UUID, params, mock(MapFragment.class),
                mock(ContentResolver.class), mock(ReactApplicationContext.class)).entry;
    }

    private void updatePath(PathLayerManager mgr, String uuid, ReadableMap params) throws Exception {
        mgr.update(uuid, params, mock(MapFragment.class), mock(ContentResolver.class));
    }

    /** The drawables continue each other and together are the line. */
    private void assertDraws(double[][] coords, PathLayerManager.PathEntry entry) {
        List<Coordinate> drawn = new ArrayList<>();
        for (LineDrawable drawable : entry.drawables) {
            Coordinate[] chunk = drawable.getGeometry().getCoordinates();
            assertTrue("chunk is not too long", chunk.length <= PathLayerManager.CHUNK_POINTS);
            if (!drawn.isEmpty()) {
                assertTrue("neighbouring chunks share their end point",
                        drawn.get(drawn.size() - 1).equals2D(chunk[0]));
            }
            for (int i = drawn.isEmpty() ? 0 : 1; i < chunk.length; i++) {
                drawn.add(chunk[i]);
            }
        }
        assertEquals(coords.length, drawn.size());
        for (int i = 0; i < coords.length; i++) {
            assertEquals(coords[i][0], drawn.get(i).x, 0);
            assertEquals(coords[i][1], drawn.get(i).y, 0);
        }
        assertEquals("the layer has exactly these drawables",
                new java.util.HashSet<Drawable>(entry.drawables), new java.util.HashSet<>(addedDrawables));
        assertEquals(entry.drawables.size(), addedDrawables.size());
    }

    @Test
    public void longLine_isDrawnInChunks() throws Exception {
        int[][] pointsAndChunks = {{2, 1}, {99, 1}, {100, 1}, {101, 2}, {199, 2}, {200, 3}, {1000, 11}};
        PathLayerManager mgr = createManagerWithFakeLayer();
        for (int[] expected : pointsAndChunks) {
            double[][] coords = line(expected[0]);
            PathLayerManager.PathEntry entry = createPath(mgr, "path", pathParams(coords, null));
            assertEquals(expected[0] + " points", expected[1], entry.drawables.size());
            assertDraws(coords, entry);
            mgr.remove("path");
            // Removing the last entry also prunes its fragment.
            createManagerWithFakeLayer();
        }
    }

    @Test
    public void repeatedPositions_areDrawnOnce() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        double[][] coords = {{13, 52}, {13, 52}, {13.1, 52}, {13.1, 52}, {13.2, 52}, {13.2, 52}};
        PathLayerManager.PathEntry entry = createPath(mgr, "path", pathParams(coords, null));
        assertDraws(new double[][]{{13, 52}, {13.1, 52}, {13.2, 52}}, entry);
        assertEquals("the entry keeps all coordinates", 6, entry.jtsCoordinates.length);
    }

    @Test
    public void lineOfEqualPositions_isNoError() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        PathLayerManager.PathEntry entry = createPath(mgr, "path",
                pathParams(new double[][]{{13, 52}, {13, 52}, {13, 52}}, null));
        assertEquals(1, entry.drawables.size());
        assertEquals(2, entry.drawables.get(0).getGeometry().getNumPoints());
    }

    @Test
    public void patternedLine_isOneDrawable() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        PathLayerManager.PathEntry entry = createPath(mgr, "path", pathParams(line(250), stipplePaint()));
        assertEquals(1, entry.drawables.size());
        updatePath(mgr, "path", pathParams(line(260), null));
        assertEquals(1, entry.drawables.size());
        assertEquals(260, entry.drawables.get(0).getGeometry().getNumPoints());
        assertEquals(1, addedDrawables.size());
    }

    @Test
    public void growingLine_fillsUpTheLastChunk() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        PathLayerManager.PathEntry entry = createPath(mgr, "path", pathParams(line(1), null));
        assertEquals(0, entry.drawables.size());
        for (int points : new int[]{2, 3, 4, 98, 99, 100, 101, 102, 198, 199, 200, 201}) {
            List<LineDrawable> before = new ArrayList<>(entry.drawables);
            updatePath(mgr, "path", pathParams(line(points), null));
            assertDraws(line(points), entry);
            assertEquals(points + " points", (points - 2) / 99 + 1, entry.drawables.size());
            for (int i = 0; i < before.size() - 1; i++) {
                assertSame("only the last chunk changes", before.get(i), entry.drawables.get(i));
            }
        }
    }

    @Test
    public void growingLine_severalChunksAtOnce() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        PathLayerManager.PathEntry entry = createPath(mgr, "path", pathParams(line(150), null));
        updatePath(mgr, "path", pathParams(line(420), null));
        assertDraws(line(420), entry);
        assertEquals(5, entry.drawables.size());
    }

    /** The line must be complete whenever the worker thread can look at it. */
    @Test
    public void update_addsTheNewDrawablesBeforeItRemovesTheOld() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        createPath(mgr, "path", pathParams(line(10), null));
        doAnswer(inv -> {
            assertTrue("under the monitor of the layer", Thread.holdsLock(mockVectorLayer));
            addedDrawables.remove((Object) inv.getArgument(0));
            assertFalse("something is drawn", addedDrawables.isEmpty());
            return null;
        }).when(mockVectorLayer).remove(any(Drawable.class));
        updatePath(mgr, "path", pathParams(line(11), null));
        updatePath(mgr, "path", pathParams(new double[][]{{1, 2}, {3, 4}}, null));
        assertEquals(1, addedDrawables.size());
        // tearDown removes the line itself.
        doNothing().when(mockVectorLayer).remove(any(Drawable.class));
    }

    @Test
    public void growingLine_keepsDrawablesOfASubclass() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        PathLayerManager.PathEntry entry = createPath(mgr, "path", pathParams(line(5), null));
        // What the color ramp extension does after its super call.
        addedDrawables.clear();
        entry.drawables.clear();
        LineDrawable own = new LineDrawable(new double[]{13, 52, 13.004, 52}, entry.lastStyle);
        entry.drawables.add(own);
        addedDrawables.add(own);

        updatePath(mgr, "path", pathParams(line(7), null));

        assertEquals(2, entry.drawables.size());
        assertSame(own, entry.drawables.get(0));
        assertEquals("from the last old point on",
                3, entry.drawables.get(1).getGeometry().getNumPoints());
    }

    @Test
    public void update_withoutAChangeDrawsNothing() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        PathLayerManager.PathEntry entry = createPath(mgr, "path", pathParams(line(150), paint("#00ff00")));
        List<LineDrawable> before = new ArrayList<>(entry.drawables);
        clearInvocations(mockVectorLayer);

        updatePath(mgr, "path", pathParams(line(150), null));
        updatePath(mgr, "path", pathParams(line(150), paint("#00ff00")));

        assertEquals(before, entry.drawables);
        verify(mockVectorLayer, never()).add(any(Drawable.class));
        verify(mockVectorLayer, never()).remove(any(Drawable.class));
        verify(mockVectorLayer, never()).update();
    }

    @Test
    public void update_ofElevationsIsStoredButNotDrawn() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        PathLayerManager.PathEntry entry = createPath(mgr, "path",
                pathParams(new double[][]{{13, 52, 1}, {14, 53, 2}}, null));
        LineDrawable before = entry.drawables.get(0);
        updatePath(mgr, "path", pathParams(new double[][]{{13, 52, 100}, {14, 53, 200}}, null));
        assertSame(before, entry.drawables.get(0));
        assertEquals(200, entry.jtsCoordinates[1].z, 0);
    }

    @Test
    public void update_ofThePaintDrawsAgain() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        PathLayerManager.PathEntry entry = createPath(mgr, "path", pathParams(line(150), paint("#00ff00")));
        Style before = entry.lastStyle;
        updatePath(mgr, "path", pathParams(line(150), paint("#0000ff")));
        assertDraws(line(150), entry);
        assertNotSame(before, entry.lastStyle);
        for (LineDrawable drawable : entry.drawables) {
            assertSame(entry.lastStyle, drawable.getStyle());
        }
    }

    @Test
    public void update_keepsThePriority() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        PathLayerManager.PathEntry entry = createPath(mgr, "path", pathParams(line(5), null));
        entry.positionIndex = 7000;
        updatePath(mgr, "path", pathParams(line(120), null));
        for (LineDrawable drawable : entry.drawables) {
            assertEquals(7000, drawable.getPriority());
        }
    }

    /** updateAnchoredEntries finds the drawables of a point by its index. */
    @Test
    public void anchoredLine_hasOneDrawablePerSegment() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        when(mockMap.getMapPosition()).thenReturn(new org.oscim.core.MapPosition(50, 10, 1000));
        PathLayerManager.PathEntry entry = createPath(mgr, "path", pathParams(line(4), null));
        assertEquals(1, entry.drawables.size());

        ReadableMap anchored = pathParams(line(4), null);
        addScreenPoint(anchored, 4);
        updatePath(mgr, "path", anchored);

        assertEquals(5, entry.jtsCoordinates.length);
        assertEquals(4, entry.drawables.size());
        assertEquals(4, addedDrawables.size());
        for (int i = 0; i < 4; i++) {
            Coordinate[] segment = entry.drawables.get(i).getGeometry().getCoordinates();
            assertEquals(2, segment.length);
            assertTrue("reversed", segment[0].equals2D(entry.jtsCoordinates[i + 1]));
            assertTrue("reversed", segment[1].equals2D(entry.jtsCoordinates[i]));
        }

        ReadableMap plain = pathParams(line(4), null);
        clearScreenPoints(plain);
        updatePath(mgr, "path", plain);

        assertTrue(entry.anchors.isEmpty());
        assertDraws(line(4), entry);
        assertEquals(1, entry.drawables.size());
    }

    @Test
    public void entriesWithTheSamePaint_shareTheStyle() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        Style a = createPath(mgr, "a", pathParams(line(2), paint("#00ff00"))).lastStyle;
        Style b = createPath(mgr, "b", pathParams(line(3), paint("#00ff00"))).lastStyle;
        Style c = createPath(mgr, "c", pathParams(line(3), paint("#0000ff"))).lastStyle;
        assertSame(a, b);
        assertNotSame(a, c);
    }

    @Test
    public void sharedStyles_areBounded() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        for (int i = 0; i < PathLayerManager.MAX_SHARED_STYLES + 10; i++) {
            createPath(mgr, "path-" + i, pathParams(line(2), paint(String.format("#0000%02x", i))));
        }
        Field f = PathLayerManager.class.getDeclaredField("sharedStyles");
        f.setAccessible(true);
        assertEquals(PathLayerManager.MAX_SHARED_STYLES, ((java.util.Map<?, ?>) f.get(mgr)).size());
    }

    /** Fails when a new vtm has more fields: lines would get the style of others. */
    @Test
    public void styleKey_hasAllFieldsOfAStyle() {
        int fields = 0;
        for (Field field : Style.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
                assertTrue(field.getName() + " is immutable", Modifier.isFinal(field.getModifiers()));
                fields++;
            }
        }
        assertEquals(fields, PathLayerManager.styleKey(Style.builder().build()).size());
    }

    // ------------------------------------------------------------------
    // Gesture support of the shared layer
    // ------------------------------------------------------------------

    private void verifyGestureSupport(boolean expected) {
        verify(mockVectorLayer, times(1)).setSupportsGestures(expected);
        verify(mockVectorLayer, never()).setSupportsGestures(!expected);
        clearInvocations(mockVectorLayer);
    }

    @Test
    public void gestureSupport_followsTheEntries() throws Exception {
        PathLayerManager mgr = createManagerWithFakeLayer();
        createPath(mgr, "a", pathParams(line(2), null));
        verifyGestureSupport(false);

        ReadableMap withGestures = pathParams(line(2), null);
        when(withGestures.hasKey("supportsGestures")).thenReturn(true);
        when(withGestures.getBoolean("supportsGestures")).thenReturn(true);
        createPath(mgr, "b", withGestures);
        verifyGestureSupport(true);

        mgr.updateSupportsGestures("a", true);
        verifyGestureSupport(true);
        mgr.updateSupportsGestures("a", true);
        verifyGestureSupport(true);
        mgr.updateSupportsGestures("a", false);
        verifyGestureSupport(true);

        createPath(mgr, "c", pathParams(line(2), null));
        verifyGestureSupport(true);
        mgr.remove("b");
        verifyGestureSupport(false);
        mgr.remove("unknown");
        verifyGestureSupport(false);
    }

    // ------------------------------------------------------------------
    // buildCreateResponse
    //
    // NOTE: buildCreateResponse internally creates a WritableNativeMap,
    // which requires native library loading (SoLoader / HybridData) that is
    // unavailable in Robolectric. The method is exercised indirectly through
    // the updateEntry tests above when responseInclude IS provided, but
    // direct WritableNativeMap unit tests need a device or emulator.
    // ------------------------------------------------------------------
}
