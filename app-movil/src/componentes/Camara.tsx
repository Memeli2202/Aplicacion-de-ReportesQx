import { useRef, useState } from 'react';
import { ActivityIndicator, Modal, Pressable, StyleSheet, Text, View } from 'react-native';
import { CameraView, useCameraPermissions } from 'expo-camera';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Boton } from './Boton';
import { colores, estilos } from './estilos';

interface Props {
  visible: boolean;
  /** Se llama con cada foto tomada (archivo temporal en caché). */
  onFoto: (uri: string) => Promise<void>;
  onCerrar: () => void;
  cantidad: number;
}

/**
 * Cámara a pantalla completa para fotos sueltas (placas, pantallas, papeles
 * que no son una hoja plana). Las fotos van a la caché de la app, nunca a la
 * galería.
 */
export function Camara({ visible, onFoto, onCerrar, cantidad }: Props) {
  const [permiso, pedirPermiso] = useCameraPermissions();
  const camara = useRef<CameraView>(null);
  const [lista, setLista] = useState(false);
  const [tomando, setTomando] = useState(false);

  const tomar = async () => {
    if (!camara.current || tomando) return;
    setTomando(true);
    try {
      const foto = await camara.current.takePictureAsync({ quality: 0.9 });
      if (foto?.uri) await onFoto(foto.uri);
    } finally {
      setTomando(false);
    }
  };

  return (
    <Modal visible={visible} animationType="slide" onRequestClose={onCerrar}>
      <SafeAreaView style={{ flex: 1, backgroundColor: '#000' }}>
        {!permiso ? (
          <ActivityIndicator style={{ flex: 1 }} color="#fff" />
        ) : !permiso.granted ? (
          <View style={[estilos.contenido, { flex: 1, justifyContent: 'center', backgroundColor: colores.fondo }]}>
            <Text style={[estilos.texto, { textAlign: 'center' }]}>
              Doctor Helper necesita permiso para usar la cámara.
            </Text>
            <Boton titulo="Dar permiso" onPress={pedirPermiso} />
            <Boton titulo="Cancelar" tipo="secundario" onPress={onCerrar} />
          </View>
        ) : (
          <View style={{ flex: 1 }}>
            <CameraView ref={camara} style={{ flex: 1 }} facing="back" onCameraReady={() => setLista(true)} />
            <View style={s.barra}>
              <Pressable onPress={onCerrar} hitSlop={12}>
                <Text style={s.textoBarra}>{cantidad > 0 ? `Listo (${cantidad})` : 'Cancelar'}</Text>
              </Pressable>
              <Pressable
                onPress={tomar}
                disabled={!lista || tomando}
                style={({ pressed }) => [s.disparador, { opacity: !lista || tomando ? 0.4 : pressed ? 0.7 : 1 }]}
                accessibilityLabel="Tomar foto"
              >
                {tomando && <ActivityIndicator color={colores.primario} />}
              </Pressable>
              <View style={{ width: 80 }} />
            </View>
          </View>
        )}
      </SafeAreaView>
    </Modal>
  );
}

const s = StyleSheet.create({
  barra: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: 24,
    paddingVertical: 20,
    backgroundColor: '#000',
  },
  textoBarra: { color: '#fff', fontSize: 17, width: 80 },
  disparador: {
    width: 72,
    height: 72,
    borderRadius: 36,
    backgroundColor: '#fff',
    borderWidth: 4,
    borderColor: '#bbb',
    alignItems: 'center',
    justifyContent: 'center',
  },
});
