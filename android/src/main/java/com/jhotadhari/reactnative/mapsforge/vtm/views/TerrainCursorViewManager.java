package com.jhotadhari.reactnative.mapsforge.vtm.views;

import androidx.annotation.NonNull;

import com.facebook.react.module.annotations.ReactModule;
import com.facebook.react.uimanager.ThemedReactContext;
import com.facebook.react.uimanager.ViewGroupManager;
import com.facebook.react.uimanager.ViewManagerDelegate;
import com.facebook.react.uimanager.annotations.ReactProp;
import com.facebook.react.viewmanagers.TerrainCursorViewManagerDelegate;
import com.facebook.react.viewmanagers.TerrainCursorViewManagerInterface;

@ReactModule(name = TerrainCursorViewManager.NAME)
public class TerrainCursorViewManager extends ViewGroupManager<TerrainCursorView> implements TerrainCursorViewManagerInterface<TerrainCursorView> {

	public static final String NAME = "TerrainCursorView";

	private final ViewManagerDelegate<TerrainCursorView> mDelegate;

	public TerrainCursorViewManager() {
		mDelegate = new TerrainCursorViewManagerDelegate<>( this );
	}

	@Override
	public ViewManagerDelegate<TerrainCursorView> getDelegate() {
		return mDelegate;
	}

	@NonNull
	@Override
	public String getName() {
		return NAME;
	}

	@NonNull
	@Override
	public TerrainCursorView createViewInstance( @NonNull ThemedReactContext context ) {
		return new TerrainCursorView( context );
	}

	@ReactProp( name = "mapHandle" )
	@Override
	public void setMapHandle( TerrainCursorView view, int value ) {
		view.setMapHandle( value );
	}

	@Override
	public void onDropViewInstance( @NonNull TerrainCursorView view ) {
		view.destroy();
		super.onDropViewInstance( view );
	}
}
