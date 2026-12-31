package com.jhotadhari.reactnative.mapsforge.vtm.views;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

@RunWith( RobolectricTestRunner.class )
@Config( sdk = 33 )
@GraphicsMode( GraphicsMode.Mode.NATIVE )
public class TerrainCursorViewTest {

	private static final int HANDLE = 4712;
	private static final int SIZE = 20;

	private final Context context = RuntimeEnvironment.getApplication();
	private final TerrainCursorView cursor = new TerrainCursorView( context );
	private final View child = new View( context );
	private FrameLayout parent;

	@Before
	public void showInAWindow() {
		child.setBackgroundColor( Color.RED );
		cursor.addView( child );
		child.layout( 0, 0, SIZE, SIZE );
		Activity activity = Robolectric.buildActivity( Activity.class ).setup().get();
		parent = new FrameLayout( activity );
		parent.addView( cursor, SIZE, SIZE );
		activity.setContentView( parent );
		waitForFrames();
	}

	/** The picture is taken with the next frame. */
	private static void waitForFrames() {
		ShadowLooper.idleMainLooper( 100, TimeUnit.MILLISECONDS );
	}

	@After
	public void tearDown() {
		cursor.destroy();
	}

	private int drawnOnScreen() {
		Bitmap screen = Bitmap.createBitmap( SIZE, SIZE, Bitmap.Config.ARGB_8888 );
		parent.draw( new Canvas( screen ) );
		return screen.getPixel( SIZE / 2, SIZE / 2 );
	}

	@Test
	public void takesAPictureOfItsChildren() {
		Bitmap picture = cursor.getPicture();
		assertNotNull( picture );
		assertEquals( SIZE, picture.getWidth() );
		assertEquals( Color.RED, picture.getPixel( SIZE / 2, SIZE / 2 ) );
	}

	@Test
	public void takesANewPictureWhenAChildHasChanged() {
		Bitmap last = cursor.getPicture();
		child.setBackgroundColor( Color.BLUE );
		waitForFrames();
		assertNotSame( last, cursor.getPicture() );
		assertEquals( Color.BLUE, cursor.getPicture().getPixel( SIZE / 2, SIZE / 2 ) );
	}

	@Test
	public void showsItsChildrenOnlyWhileTheMapDoesNot() {
		assertEquals( Color.RED, drawnOnScreen() );
		cursor.setShownByMap( true );
		assertEquals( Color.TRANSPARENT, drawnOnScreen() );
		cursor.setShownByMap( false );
		assertEquals( Color.RED, drawnOnScreen() );
	}

	/** For example when an image is loaded after the map has taken over. */
	@Test
	public void takesPicturesAlsoWhileTheMapShowsIt() {
		cursor.setShownByMap( true );
		child.setBackgroundColor( Color.BLUE );
		waitForFrames();
		assertEquals( Color.BLUE, cursor.getPicture().getPixel( SIZE / 2, SIZE / 2 ) );
	}

	/** Android can skip drawing it again, see {@link TerrainCursorView#setShownByMap}. */
	@Test
	public void isHiddenWithoutBeingDrawnAgain() {
		cursor.setShownByMap( true );
		assertEquals( 0, cursor.getAlpha(), 0 );
	}

	@Test
	public void isFoundByTheHandleOfTheMap() {
		cursor.setMapHandle( HANDLE );
		assertSame( cursor, TerrainCursorView.get( HANDLE ) );
		cursor.destroy();
		assertNull( TerrainCursorView.get( HANDLE ) );
	}

	/** React may create the new one before it removes the old one. */
	@Test
	public void removingAnOldCursorLeavesALaterOneAlone() {
		cursor.setMapHandle( HANDLE );
		TerrainCursorView later = new TerrainCursorView( context );
		later.setMapHandle( HANDLE );
		cursor.destroy();
		assertSame( later, TerrainCursorView.get( HANDLE ) );
		later.destroy();
	}
}
