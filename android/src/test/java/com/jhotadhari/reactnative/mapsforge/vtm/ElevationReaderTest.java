package com.jhotadhari.reactnative.mapsforge.vtm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mapsforge.map.android.hills.DemFileAndroidContent;
import org.mapsforge.map.android.hills.DemFileZipEntryAndroidContent;
import org.mapsforge.map.android.hills.DemFolderAndroidContent;
import org.mapsforge.map.layer.hills.DemFile;
import org.mapsforge.map.layer.hills.DemFileFS;
import org.mapsforge.map.layer.hills.DemFileZipEntryFS;
import org.mapsforge.map.layer.hills.DemFolder;
import org.mapsforge.map.layer.hills.DemFolderFS;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@RunWith( RobolectricTestRunner.class )
@Config( sdk = 33 )
public class ElevationReaderTest {

	@Rule
	public final TemporaryFolder tmp = new TemporaryFolder();

	/** A square tile of {@code size} rows with every sample set to {@code height}. */
	private static byte[] tile( int size, int height ) {
		ByteBuffer buf = ByteBuffer.allocate( size * size * 2 );
		while ( buf.hasRemaining() ) {
			buf.putShort( (short) height );
		}
		return buf.array();
	}

	/** @param entries name, content, name, content, … A {@code null} content adds a folder. */
	private static byte[] zip( Object... entries ) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try ( ZipOutputStream out = new ZipOutputStream( bytes ) ) {
			for ( int i = 0; i < entries.length; i += 2 ) {
				out.putNextEntry( new ZipEntry( (String) entries[ i ] ) );
				if ( entries[ i + 1 ] != null ) {
					out.write( (byte[]) entries[ i + 1 ] );
				}
				out.closeEntry();
			}
		}
		return bytes.toByteArray();
	}

	private File write( File file, byte[] content ) throws IOException {
		try ( FileOutputStream out = new FileOutputStream( file ) ) {
			out.write( content );
		}
		return file;
	}

	private ElevationReader readerForZip( Object... entries ) throws IOException {
		write( new File( tmp.getRoot(), "E19.zip" ), zip( entries ) );
		return new ElevationReader( new DemFolderFS( tmp.getRoot() ) );
	}

	@Test
	public void findsATileInAFolderInsideAZip() throws IOException {
		ElevationReader reader = readerForZip(
			"E19/", null,
			"E19/S17W067.hgt", tile( 3, 123 )
		);

		assertTrue( reader.hasDataFor( -66.5, -16.5 ) );
		assertEquals( 123, reader.getElevationBlocking( -66.5, -16.5 ), 1e-6 );
	}

	@Test
	public void findsATileInNestedFoldersInsideAZip() throws IOException {
		ElevationReader reader = readerForZip( "a/b/N47E011.HGT", tile( 3, 7 ) );

		assertEquals( 7, reader.getElevationBlocking( 11.5, 47.5 ), 1e-6 );
	}

	@Test
	public void findsATileAtTheTopOfAZip() throws IOException {
		ElevationReader reader = readerForZip( "N47E011.hgt", tile( 3, 45 ) );

		assertEquals( 45, reader.getElevationBlocking( 11.5, 47.5 ), 1e-6 );
	}

	@Test
	public void ignoresOtherFilesInAZip() throws IOException {
		ElevationReader reader = readerForZip(
			"E19/readme.txt", new byte[] { 1, 2, 3 },
			"E19/S17W067.hgt", tile( 3, 123 ),
			// A file that isn't a tile, in a folder that is named like one.
			"N47E011.hgt/notes.txt", new byte[] { 1 },
			"E19/N47E011.hgt.txt", new byte[] { 1 },
			"__MACOSX/E19/._S17W067.hgt", new byte[] { 1, 2 }
		);

		assertEquals( 123, reader.getElevationBlocking( -66.5, -16.5 ), 1e-6 );
		assertFalse( reader.hasDataFor( 11.5, 47.5 ) );
	}

	@Test
	public void findsATileInAFolderInsideAContentZip() throws IOException {
		byte[] zipped = zip( "E19/", null, "E19/S17W067.hgt", tile( 3, 123 ) );
		Uri uri = Uri.parse( "content://dem/E19.zip" );
		Shadows.shadowOf( RuntimeEnvironment.getApplication().getContentResolver() )
			.registerInputStreamSupplier( uri, () -> new ByteArrayInputStream( zipped ) );
		DemFile file = new DemFileZipEntryAndroidContent(
			"E19/S17W067.hgt",
			3 * 3 * 2,
			new DemFolderAndroidContent.Entry( uri, "E19.zip", false, zipped.length ),
			RuntimeEnvironment.getApplication().getContentResolver()
		);
		DemFolder folder = new DemFolder() {
			@Override
			public Iterable<DemFolder> subs() {
				return Collections.emptyList();
			}

			@Override
			public Iterable<DemFile> files() {
				return Arrays.asList( file );
			}
		};

		ElevationReader reader = new ElevationReader( folder );

		assertEquals( 123, reader.getElevationBlocking( -66.5, -16.5 ), 1e-6 );
	}

	/** Lists one zip, whatever folder is asked for. */
	public static class ZipFolderProvider extends ContentProvider {
		@Override
		public Cursor query( Uri uri, String[] projection, String selection, String[] args, String order ) {
			MatrixCursor cursor = new MatrixCursor( projection );
			cursor.addRow( new Object[] { "root/E19.zip", "E19.zip", "application/zip", 100 } );
			return cursor;
		}

		@Override
		public boolean onCreate() {
			return true;
		}

		@Override
		public String getType( Uri uri ) {
			return null;
		}

		@Override
		public Uri insert( Uri uri, ContentValues values ) {
			return null;
		}

		@Override
		public int delete( Uri uri, String selection, String[] args ) {
			return 0;
		}

		@Override
		public int update( Uri uri, ContentValues values, String selection, String[] args ) {
			return 0;
		}
	}

	@Test
	public void findsATileInAZipOfAContentFolder() throws IOException {
		byte[] zipped = zip( "E19/", null, "E19/S17W067.hgt", tile( 3, 123 ) );
		Robolectric.setupContentProvider( ZipFolderProvider.class, "dem" );
		Uri folder = DocumentsContract.buildTreeDocumentUri( "dem", "root" );
		Shadows.shadowOf( RuntimeEnvironment.getApplication().getContentResolver() )
			.registerInputStreamSupplier(
				DocumentsContract.buildDocumentUriUsingTree( folder, "root/E19.zip" ),
				() -> new ByteArrayInputStream( zipped )
			);

		ElevationReader reader = new ElevationReader( new DemFolderAndroidContent(
			folder,
			RuntimeEnvironment.getApplication(),
			RuntimeEnvironment.getApplication().getContentResolver()
		) );

		assertEquals( 123, reader.getElevationBlocking( -66.5, -16.5 ), 1e-6 );
	}

	/** A folder that lists {@code files} in exactly this order. */
	private static DemFolder folderOf( DemFile... files ) {
		return new DemFolder() {
			@Override
			public Iterable<DemFolder> subs() {
				return Collections.emptyList();
			}

			@Override
			public Iterable<DemFile> files() {
				return Arrays.asList( files );
			}
		};
	}

	private static void assertHeight( int expected, DemFile... files ) {
		ElevationReader reader = new ElevationReader( folderOf( files ) );

		assertEquals( expected, reader.getElevationBlocking( 11.5, 47.5 ), 1e-6 );
	}

	@Test
	public void prefersALooseFileToAZippedOne() throws IOException {
		File file = write( tmp.newFile( "N47E011.hgt" ), tile( 3, 1 ) );
		File zipFile = write( tmp.newFile( "E011.zip" ), zip( "E011/N47E011.hgt", tile( 3, 2 ) ) );
		DemFile loose = new DemFileFS( file );
		DemFile zipped = new DemFileZipEntryFS( zipFile, "E011/N47E011.hgt", 3 * 3 * 2 );

		assertHeight( 1, loose, zipped );
		assertHeight( 1, zipped, loose );
	}

	@Test
	public void prefersALooseContentFileToAZippedOne() throws IOException {
		byte[] plain = tile( 3, 1 );
		byte[] zipped = zip( "E011/N47E011.hgt", tile( 3, 2 ) );
		Uri fileUri = Uri.parse( "content://dem/N47E011.hgt" );
		Uri zipUri = Uri.parse( "content://dem/E011.zip" );
		ContentResolver resolver = RuntimeEnvironment.getApplication().getContentResolver();
		Shadows.shadowOf( resolver ).registerInputStreamSupplier( fileUri, () -> new ByteArrayInputStream( plain ) );
		Shadows.shadowOf( resolver ).registerInputStreamSupplier( zipUri, () -> new ByteArrayInputStream( zipped ) );
		DemFile loose = new DemFileAndroidContent(
			new DemFolderAndroidContent.Entry( fileUri, "N47E011.hgt", false, plain.length ),
			resolver
		);
		DemFile entry = new DemFileZipEntryAndroidContent(
			"E011/N47E011.hgt",
			plain.length,
			new DemFolderAndroidContent.Entry( zipUri, "E011.zip", false, zipped.length ),
			resolver
		);

		assertHeight( 1, loose, entry );
		assertHeight( 1, entry, loose );
	}

	@Test
	public void readsAOneArcSecondTileFromAZip() throws IOException {
		ElevationReader reader = readerForZip( "E011/N47E011.hgt", tile( 3601, 2000 ) );

		assertEquals( 2000, reader.getElevationBlocking( 11.99999, 47.00001 ), 1e-6 );
	}

	@Test
	public void readsAOneArcSecondFile() throws IOException {
		write( tmp.newFile( "N47E011.hgt" ), tile( 3601, 2000 ) );
		ElevationReader reader = new ElevationReader( new DemFolderFS( tmp.getRoot() ) );

		assertEquals( 2000, reader.getElevationBlocking( 11.5, 47.5 ), 1e-6 );
	}
}
