import { useState } from 'react';
import { KeyboardAvoidingView, Platform, ScrollView, Text, TextInput, View } from 'react-native';
import { Redirect } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useSesion } from '@/lib/sesion';
import { Boton } from '@/componentes/Boton';
import { colores, estilos } from '@/componentes/estilos';

/** Inicio de sesión. No hay registro: las cuentas las crea la administradora. */
export default function PantallaLogin() {
  const { sesion, cargando, aviso, iniciarSesion } = useSesion();
  const [correo, setCorreo] = useState('');
  const [contrasena, setContrasena] = useState('');
  const [enviando, setEnviando] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (!cargando && sesion) return <Redirect href="/" />;

  const entrar = async () => {
    if (!correo.trim() || !contrasena) {
      setError('Escriba su correo y su contraseña.');
      return;
    }
    setEnviando(true);
    setError(await iniciarSesion(correo, contrasena));
    setEnviando(false);
  };

  return (
    <SafeAreaView style={estilos.pantalla}>
      <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
        <ScrollView contentContainerStyle={{ flexGrow: 1, justifyContent: 'center', padding: 24, gap: 14 }}>
          <Text style={[estilos.titulo, { fontSize: 28, textAlign: 'center', color: colores.primario }]}>Doctor Helper</Text>
          <Text style={[estilos.textoSuave, { textAlign: 'center', marginBottom: 12 }]}>
            Documentos de pacientes
          </Text>

          {aviso && <Text style={[estilos.error, { textAlign: 'center' }]}>{aviso}</Text>}

          <View>
            <Text style={estilos.etiqueta}>Correo</Text>
            <TextInput
              style={estilos.campo}
              value={correo}
              onChangeText={setCorreo}
              autoCapitalize="none"
              autoComplete="email"
              keyboardType="email-address"
              textContentType="username"
              placeholder="correo@ejemplo.com"
            />
          </View>
          <View>
            <Text style={estilos.etiqueta}>Contraseña</Text>
            <TextInput
              style={estilos.campo}
              value={contrasena}
              onChangeText={setContrasena}
              secureTextEntry
              autoComplete="password"
              textContentType="password"
              onSubmitEditing={entrar}
            />
          </View>

          {error && <Text style={estilos.error}>{error}</Text>}
          <Boton titulo="Iniciar sesión" onPress={entrar} cargando={enviando || cargando} />
          <Text style={[estilos.textoSuave, { textAlign: 'center', marginTop: 8 }]}>
            ¿No tiene cuenta? Pídala a la administradora del consultorio.
          </Text>
        </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}
