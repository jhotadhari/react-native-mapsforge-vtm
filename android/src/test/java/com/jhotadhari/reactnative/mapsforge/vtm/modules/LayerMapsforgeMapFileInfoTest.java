package com.jhotadhari.reactnative.mapsforge.vtm.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.net.Uri;

import androidx.documentfile.provider.DocumentFile;

import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.JavaOnlyArray;
import com.facebook.react.bridge.JavaOnlyMap;
import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReadableArray;
import com.facebook.react.bridge.ReadableMap;
import com.facebook.react.bridge.WritableMap;
import com.jhotadhari.reactnative.mapsforge.vtm.Utils;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@RunWith( RobolectricTestRunner.class )
@Config( sdk = 33 )
public class LayerMapsforgeMapFileInfoTest {

	@Rule
	public final TemporaryFolder tmp = new TemporaryFolder();

	private MockedStatic<Arguments> arguments;
	private final LayerMapsforge module = new LayerMapsforge( mock( ReactApplicationContext.class ) );
	private final Promise promise = mock( Promise.class );

	@Before
	public void useJavaMaps() {
		arguments = mockStatic( Arguments.class );
		arguments.when( Arguments::createMap ).thenAnswer( i -> new JavaOnlyMap() );
		arguments.when( Arguments::createArray ).thenAnswer( i -> new JavaOnlyArray() );
	}

	@After
	public void close() {
		arguments.close();
	}

	private static void writeString( DataOutputStream out, String value ) throws IOException {
		byte[] bytes = value.getBytes( StandardCharsets.UTF_8 );
		out.writeByte( bytes.length ); // Variable length: one byte below 128.
		out.write( bytes );
	}

	/** A map file with a header and an empty sub-file, covering 42.25/-1.5 to 43.5/2.75. */
	private File mapFile() throws IOException {
		byte[] magic = "mapsforge binary OSM".getBytes( StandardCharsets.UTF_8 );
		String comment = "a comment that makes the header long enough";
		ByteArrayOutputStream rest = new ByteArrayOutputStream();
		DataOutputStream body = new DataOutputStream( rest );
		body.writeInt( 42_250_000 );
		body.writeInt( -1_500_000 );
		body.writeInt( 43_500_000 );
		body.writeInt( 2_750_000 );
		body.writeShort( 256 );
		writeString( body, "Mercator" );
		body.writeByte( 0x08 ); // Has a comment.
		writeString( body, comment );
		body.writeShort( 0 ); // POI tags.
		body.writeShort( 0 ); // Way tags.
		body.writeByte( 1 ); // Sub-files.
		body.writeByte( 14 );
		body.writeByte( 0 );
		body.writeByte( 21 );

		int headerSize = 4 + 8 + 8 + rest.size() + 8 + 8;
		int startAddress = magic.length + 4 + headerSize;
		int subFileSize = 1000;
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		DataOutputStream out = new DataOutputStream( bytes );
		out.write( magic );
		out.writeInt( headerSize );
		out.writeInt( 3 ); // File version.
		out.writeLong( startAddress + subFileSize );
		out.writeLong( 1_600_000_000_000L ); // Map date.
		out.write( rest.toByteArray() );
		out.writeLong( startAddress );
		out.writeLong( subFileSize );
		out.write( new byte[ subFileSize ] );

		File file = tmp.newFile( "test.map" );
		try ( FileOutputStream stream = new FileOutputStream( file ) ) {
			stream.write( bytes.toByteArray() );
		}
		return file;
	}

	private void assertRejected() {
		verify( promise, never() ).resolve( any() );
		// WritableNativeMap needs JNI, so Utils.promiseReject takes its fallback.
		verify( promise ).reject( eq( "error" ), any( String.class ) );
	}

	private void getMapFileInfo( String path ) {
		module.getMapFileInfo( JavaOnlyMap.of( "mapFile", path ), promise );
	}

	@Test
	public void resolvesTheAreaOfAMapFile() throws IOException {
		getMapFileInfo( mapFile().getAbsolutePath() );

		ArgumentCaptor<WritableMap> response = ArgumentCaptor.forClass( WritableMap.class );
		verify( promise ).resolve( response.capture() );
		ReadableMap info = response.getValue();
		ReadableArray bbox = info.getArray( "bbox" );
		assertEquals( -1.5, bbox.getDouble( 0 ), 1e-9 );
		assertEquals( 42.25, bbox.getDouble( 1 ), 1e-9 );
		assertEquals( 2.75, bbox.getDouble( 2 ), 1e-9 );
		assertEquals( 43.5, bbox.getDouble( 3 ), 1e-9 );
		assertEquals( 0.625, info.getArray( "center" ).getDouble( 0 ), 1e-6 );
		assertEquals( 42.875, info.getArray( "center" ).getDouble( 1 ), 1e-6 );
		assertEquals( 3, info.getInt( "fileVersion" ) );
		assertEquals( "1600000000000", info.getString( "mapDate" ) );
	}

	/** Calls with a content:// URI whose stream is {@code stream}. */
	private void getMapFileInfoFromContent( InputStream stream, boolean hasPermission ) {
		Uri uri = Uri.parse( "content://maps/test.map" );
		Context context = RuntimeEnvironment.getApplication();
		Shadows.shadowOf( context.getContentResolver() ).registerInputStreamSupplier( uri, () -> stream );
		ReactApplicationContext reactContext = mock( ReactApplicationContext.class );
		when( reactContext.getContentResolver() ).thenReturn( context.getContentResolver() );
		DocumentFile document = mock( DocumentFile.class );
		when( document.exists() ).thenReturn( true );
		when( document.isFile() ).thenReturn( true );
		try (
			MockedStatic<DocumentFile> documents = mockStatic( DocumentFile.class );
			MockedStatic<Utils> utils = mockStatic( Utils.class, CALLS_REAL_METHODS )
		) {
			documents.when( () -> DocumentFile.fromSingleUri( reactContext, uri ) ).thenReturn( document );
			utils.when( () -> Utils.hasScopedStoragePermission( reactContext, uri.toString(), false ) ).thenReturn( hasPermission );
			new LayerMapsforge( reactContext ).getMapFileInfo( JavaOnlyMap.of( "mapFile", uri.toString() ), promise );
		}
	}

	@Test
	public void resolvesForAContentUriAndClosesTheStream() throws IOException {
		FileInputStream stream = new FileInputStream( mapFile() );

		getMapFileInfoFromContent( stream, true );

		verify( promise ).resolve( any() );
		assertFalse( stream.getChannel().isOpen() );
	}

	@Test
	public void rejectsAContentUriWithoutPermission() throws IOException {
		getMapFileInfoFromContent( new FileInputStream( mapFile() ), false );

		assertRejected();
	}

	@Test
	public void closesAContentStreamThatItCannotUse() throws IOException {
		InputStream stream = mock( InputStream.class );

		getMapFileInfoFromContent( stream, true );

		assertRejected();
		verify( stream ).close();
	}

	@Test
	public void rejectsAMissingFile() {
		getMapFileInfo( new File( tmp.getRoot(), "missing.map" ).getAbsolutePath() );

		assertRejected();
	}

	@Test
	public void rejectsAFileThatIsNoMap() throws IOException {
		File file = tmp.newFile( "no.map" );
		try ( FileOutputStream stream = new FileOutputStream( file ) ) {
			stream.write( new byte[ 200 ] );
		}

		getMapFileInfo( file.getAbsolutePath() );

		assertRejected();
	}

	@Test
	public void rejectsAnEmptyFile() throws IOException {
		getMapFileInfo( tmp.newFile( "empty.map" ).getAbsolutePath() );

		assertRejected();
	}

	@Test
	public void rejectsARelativePath() {
		getMapFileInfo( "test.map" );

		assertRejected();
	}

	@Test
	public void rejectsWithoutAPath() {
		module.getMapFileInfo( new JavaOnlyMap(), promise );

		assertRejected();
	}
}
