import { useState } from 'react';
import { Alert, ScrollView, Text, TextInput, View, Pressable } from 'react-native';
import { router } from 'expo-router';
import { crearPaciente } from '@/lib/pacientes';
import { paraMostrar, validar, type TipoDocumento } from '@/lib/documento';
import { mensajeDeError } from '@/lib/supabase';
import { Boton } from '@/componentes/Boton';
import { colores, estilos } from '@/componentes/estilos';

/** Crear un paciente (nombre y documento, con las mismas reglas que el escritorio). */
export default function PantallaNuevoPaciente() {
  const [nombre, setNombre] = useState('');
  const [tipo, setTipo] = useState<TipoDocumento>('cedula');
  const [documento, setDocumento] = useState('');
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const cambiarTipo = (nuevo: TipoDocumento) => {
    setTipo(nuevo);
    setDocumento(paraMostrar(nuevo, documento));
  };

  const guardar = async () => {
    if (!nombre.trim()) {
      setError('Escriba el nombre del paciente.');
      return;
    }
    const errorDocumento = validar(tipo, documento);
    if (errorDocumento) {
      setError(errorDocumento);
      return;
    }
    setError(null);
    setGuardando(true);
    try {
      const resultado = await crearPaciente(nombre, tipo, documento);
      if (resultado.estado === 'existente') {
        Alert.alert(
          'Este paciente ya existe',
          `Ese documento pertenece a ${resultado.paciente.nombre}. Se abrirá su ficha.`,
          [{ text: 'Abrir', onPress: () => router.replace(`/paciente/${resultado.paciente.id}`) }],
        );
      } else {
        router.replace(`/paciente/${resultado.paciente.id}`);
      }
    } catch (e) {
      setError(mensajeDeError(e, 'No se pudo crear el paciente.'));
    } finally {
      setGuardando(false);
    }
  };

  return (
    <ScrollView style={estilos.pantalla} contentContainerStyle={estilos.contenido} keyboardShouldPersistTaps="handled">
      <View>
        <Text style={estilos.etiqueta}>Nombre completo</Text>
        <TextInput style={estilos.campo} value={nombre} onChangeText={setNombre} autoCapitalize="words" />
      </View>

      <View>
        <Text style={estilos.etiqueta}>Tipo de documento</Text>
        <View style={estilos.fila}>
          {(['cedula', 'pasaporte'] as const).map((t) => (
            <Pressable
              key={t}
              onPress={() => cambiarTipo(t)}
              style={[
                estilos.tarjeta,
                { flex: 1, alignItems: 'center', padding: 10 },
                tipo === t && { borderColor: colores.primario, borderWidth: 2 },
              ]}
            >
              <Text style={[estilos.texto, tipo === t && { color: colores.primario, fontWeight: '600' }]}>
                {t === 'cedula' ? 'Cédula' : 'Pasaporte'}
              </Text>
            </Pressable>
          ))}
        </View>
      </View>

      <View>
        <Text style={estilos.etiqueta}>{tipo === 'cedula' ? 'Cédula (opcional)' : 'Pasaporte (opcional)'}</Text>
        <TextInput
          style={estilos.campo}
          value={documento}
          onChangeText={(t) => setDocumento(paraMostrar(tipo, t))}
          keyboardType={tipo === 'cedula' ? 'number-pad' : 'default'}
          autoCapitalize="characters"
          autoCorrect={false}
          placeholder={tipo === 'cedula' ? '000-0000000-0' : ''}
        />
      </View>

      {error && <Text style={estilos.error}>{error}</Text>}
      <Boton titulo="Guardar paciente" onPress={guardar} cargando={guardando} />
    </ScrollView>
  );
}
