package com.jhotadhari.reactnative.mapsforge.vtm;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.oscim.core.Tile;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class SizeLimitedTileCacheTest {

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private static Set<Thread> workers() {
		Set<Thread> result = new HashSet<>();
		for (Thread t : Thread.getAllStackTraces().keySet()) {
			if ("SizeLimitedTileCache".equals(t.getName())) {
				result.add(t);
			}
		}
		return result;
	}

	private void createDisposeAndAwait(long delayMs) throws Exception {
		Set<Thread> before = workers();
		SizeLimitedTileCache cache = new SizeLimitedTileCache(
			RuntimeEnvironment.getApplication(), folder.getRoot().getAbsolutePath(), "cache" + delayMs);
		Set<Thread> created = workers();
		created.removeAll(before);
		assertEquals(1, created.size());
		Thread worker = created.iterator().next();

		Thread.sleep(delayMs);
		cache.dispose();
		worker.join(10000);

		assertFalse("worker thread must end", worker.isAlive());
		assertNull("reads miss after dispose", cache.getTile(new Tile(1, 1, (byte) 2)));
	}

	@Test
	public void dispose_stopsWorkerThread() throws Exception {
		createDisposeAndAwait(1500);
	}

	@Test
	public void dispose_whileStillOpeningTheDatabase() throws Exception {
		createDisposeAndAwait(0);
	}
}
