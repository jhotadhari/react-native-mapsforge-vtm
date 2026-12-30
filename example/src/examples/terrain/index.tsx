import { useCallback, useMemo, useState, type FC } from 'react';
import { Button, StyleSheet, Switch, Text, View } from 'react-native';
import {
	LayerBitmapTile,
	LayerHillshading,
	LayerPath,
	MapContainer,
	TerrainCursor,
	useMap,
	type Position,
} from 'react-native-mapsforge-vtm';
import type { Example } from '../../types';
import { handleMapEvent, sharedStyles } from '../../sharedDeps';
import {
	ControlPanel,
	ControlRow,
	ControlSection,
	StatusLine,
} from '../../components/ControlPanel';

// The same elevation files as in the hillshading example.
const hgtDirPath = '/sdcard/Download/test-data/hgt';
const defaultCenter: Position = [-68.88, -18.11];
const path: Position[] = [
	[-68.95, -18.15],
	[-68.88, -18.11],
	[-68.82, -18.05],
];
const pathPaint = { strokeColor: '#ff0000', strokeWidth: 5 } as const;

const ExampleComponent: FC<{ height: number; width: number }> = ({
	height,
	width,
}) => {
	const [nativeNodeHandle, setNativeNodeHandle] = useState<number | null>(
		null
	);
	const map = useMap(nativeNodeHandle);
	const [terrain, setTerrain] = useState(true);
	const [globe, setGlobe] = useState(true);
	const [multiplier, setMultiplier] = useState(1);
	const [status, setStatus] = useState('-');

	const handleTerrain = useCallback(
		(value: boolean) => {
			setTerrain(value);
			map.easeTo({ tilt: value ? 50 : 0, bearing: 0 }).catch(() => {});
		},
		[map]
	);
	const handleLowMemory = useCallback(() => {
		setTerrain(false);
		setStatus('switched off, low memory');
	}, []);
	const stylesDynamic = useMemo(
		() => StyleSheet.create({ map: { width, height } }),
		[width, height]
	);

	return (
		<View>
			<ControlPanel width={width}>
				<ControlSection>
					<ControlRow>
						<Text style={sharedStyles.text}>Terrain</Text>
						<Switch
							value={terrain}
							onValueChange={handleTerrain}
						/>
						<Text style={sharedStyles.text}>Globe</Text>
						<Switch
							value={globe}
							onValueChange={setGlobe}
						/>
					</ControlRow>
					<ControlRow>
						<Button
							title={`Heights x ${multiplier}`}
							onPress={() =>
								setMultiplier((m) => (m >= 3 ? 1 : m + 0.5))
							}
						/>
						<Button
							title="Zoom out"
							onPress={() =>
								map
									.easeTo({ zoomLevel: 2.5, tilt: 0 })
									.catch(() => {})
							}
						/>
						<Button
							title="Mountain"
							onPress={() =>
								map
									.easeTo({
										center: defaultCenter,
										zoomLevel: 13,
										tilt: 60,
									})
									.catch(() => {})
							}
						/>
					</ControlRow>
					<StatusLine
						label="Last tap on the path"
						value={status}
					/>
				</ControlSection>
			</ControlPanel>
			<View style={stylesDynamic.map}>
				<MapContainer
					nativeNodeHandle={nativeNodeHandle}
					setNativeNodeHandle={setNativeNodeHandle}
					width={width}
					height={height}
					center={defaultCenter}
					zoomLevel={12}
					tilt={50}
					terrainEnabled={terrain}
					globeEnabled={globe}
					heightMultiplier={multiplier}
					terrainHgtDirPath={hgtDirPath}
					onTerrainLowMemory={handleLowMemory}
					onError={handleMapEvent.onError}
				>
					<LayerBitmapTile />
					<LayerHillshading hgtDirPath={hgtDirPath} />
					<LayerPath
						coordinates={path}
						paint={pathPaint}
						onPress={() =>
							setStatus(new Date().toLocaleTimeString())
						}
					/>
				</MapContainer>
				<View
					style={styles.cursorWrapper}
					pointerEvents="none"
				>
					<TerrainCursor nativeNodeHandle={nativeNodeHandle}>
						<View style={styles.cursor} />
					</TerrainCursor>
				</View>
			</View>
		</View>
	);
};

const styles = StyleSheet.create({
	cursorWrapper: {
		...StyleSheet.absoluteFill,
		alignItems: 'center',
		justifyContent: 'center',
	},
	cursor: {
		width: 50,
		height: 50,
		borderRadius: 25,
		borderWidth: 6,
		borderColor: '#ff0000',
	},
});

export default {
	ExampleComponent,
	key: 'terrain',
	label: '3D terrain and globe',
	category: 'mapControls',
} as Example;
