package com.jhotadhari.reactnative.mapsforge.vtm.views;

import com.jhotadhari.reactnative.mapsforge.vtm.MapMutationQueue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.oscim.android.MapView;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class MapFragmentTest {

	private static final int HANDLE = 4711;

	/** What happens when Android destroys the activity: onDestroyView() runs first. */
	@Test
	public void onDestroy_cleansUpAlthoughTheViewIsAlreadyGone() {
		MapsforgeVtmView owner = mock(MapsforgeVtmView.class);
		when(owner.getId()).thenReturn(HANDLE);
		MapFragment fragment = new MapFragment();
		fragment.setOwner(owner);
		MapMutationQueue.get(HANDLE, mock(MapView.class));
		assertNull(fragment.getMapsforgeVtmView());
		assertNotNull(MapMutationQueue.getInstance(HANDLE));

		fragment.onDestroy();

		assertNull(MapMutationQueue.getInstance(HANDLE));
	}

	@Test
	public void onDestroy_twiceLeavesALaterMapWithTheSameIdAlone() {
		MapsforgeVtmView owner = mock(MapsforgeVtmView.class);
		when(owner.getId()).thenReturn(HANDLE);
		MapFragment fragment = new MapFragment();
		fragment.setOwner(owner);
		fragment.onDestroy();
		MapMutationQueue.get(HANDLE, mock(MapView.class));

		fragment.onDestroy();

		assertNotNull(MapMutationQueue.getInstance(HANDLE));
		MapMutationQueue.remove(HANDLE);
	}
}
