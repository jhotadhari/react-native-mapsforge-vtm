import { codegenNativeComponent } from 'react-native';
import type { CodegenTypes, ViewProps } from 'react-native';

interface TerrainCursorViewProps extends ViewProps {
	/** The nativeNodeHandle of the map, 0 for none. */
	mapHandle?: CodegenTypes.WithDefault<CodegenTypes.Int32, 0>;
}

export default codegenNativeComponent<TerrainCursorViewProps>(
	'TerrainCursorView'
);
