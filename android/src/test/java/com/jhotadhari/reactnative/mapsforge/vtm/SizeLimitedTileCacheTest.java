package com.jhotadhari.reactnative.mapsforge.vtm;

import android.database.sqlite.SQLiteDatabase;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.oscim.core.Tile;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.SQLiteMode;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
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

	private static void save(SizeLimitedTileCache cache, Tile tile, int bytes) throws Exception {
		ByteArrayOutputStream data = new ByteArrayOutputStream();
		data.write(new byte[bytes]);
		cache.saveTile(tile, data, true);
	}

	/** Writes are skipped until the database is open. */
	private static void awaitReady(SizeLimitedTileCache cache) throws Exception {
		Tile probe = new Tile(0, 0, (byte) 1);
		for (int i = 0; i < 200 && cache.getTile(probe) == null; i++) {
			save(cache, probe, 1);
			Thread.sleep(50);
		}
		assertNotNull("cache must get ready", cache.getTile(probe));
	}

	/** Version 1 is what vtm's own TileCache wrote, i.e. this library up to 0.10.0. */
	@Test
	public void upgrade_discardsCachesOfVersion1() throws Exception {
		File file = new File(folder.getRoot(), "v1");
		SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(file, null);
		db.execSQL("CREATE TABLE tiles(x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL,"
			+ " time LONG NOT NULL, last_access LONG NOT NULL, data BLOB, PRIMARY KEY(x,y,z));");
		db.execSQL("INSERT INTO tiles VALUES(1, 1, 2, 0, 0, x'00')");
		db.setVersion(1);
		db.close();

		SizeLimitedTileCache cache = new SizeLimitedTileCache(
			RuntimeEnvironment.getApplication(), folder.getRoot().getAbsolutePath(), "v1");
		awaitReady(cache);
		assertNull("may be damaged", cache.getTile(new Tile(1, 1, (byte) 2)));
		cache.dispose();
	}

	@Test
	public void trimmer_sleepsUntilOverBudgetThenEvicts() throws Exception {
		Set<Thread> before = workers();
		SizeLimitedTileCache cache = new SizeLimitedTileCache(
			RuntimeEnvironment.getApplication(), folder.getRoot().getAbsolutePath(), "trim");
		Set<Thread> created = workers();
		created.removeAll(before);
		Thread worker = created.iterator().next();
		cache.setCacheSize(1000);
		awaitReady(cache);

		Thread.sleep(500);
		for (int i = 0; i < 20; i++) {
			assertEquals("no polling under budget", Thread.State.WAITING, worker.getState());
			Thread.sleep(20);
		}

		Tile old = new Tile(1, 1, (byte) 2);
		Tile recent = new Tile(2, 1, (byte) 2);
		save(cache, old, 800);
		Thread.sleep(10);
		save(cache, recent, 800);
		for (int i = 0; i < 100 && cache.getTile(old) != null; i++) {
			// Keeps it the most recently used one, whatever the reads above do.
			cache.getTile(recent);
			Thread.sleep(50);
		}
		assertNotNull(cache.getTile(recent));
		cache.dispose();
		worker.join(10000);
		assertFalse("a waiting worker must end too", worker.isAlive());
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
