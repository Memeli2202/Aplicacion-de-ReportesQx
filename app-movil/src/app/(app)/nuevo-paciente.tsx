import { useState } from 'react';
import { Alert, ScrollView, Text, TextInput, View, Pressable } from 'react-native';
import { router } from 'expo-router';
import { crearPaciente, type DatosSeguro } from '@/lib/pacientes';
import { paraMostrar, validar, type TipoDocumento } from '@/lib/documento';
import { mensajeDeError } from '@/lib/supabase';
import { useSesion } from '@/lib/sesion';
import { Boton } from '@/componentes/Boton';
import { CamposSeguro } from '@/componentes/CamposSeguro';
import { colores, estilos } from '@/componentes/estilos';

/**
 * Crear un paciente: nombre y documento (con las mismas reglas que el
 * escritorio), el doctor que lo atiende, su ARS y número de asegurado.
 */
export default function PantallaNuevoPaciente() {
  const { doctores } = useSesion();
  const [seguro, setSeguro] = useState<DatosSeguro>({
    doctorId: doctores.length === 1 ? doctores[0].id : null,
    ars: '',
    numeroAsegurado: '',
  });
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
    if (!documento.trim()) {
      setError(tipo === 'cedula' ? 'Escriba la cédula del paciente.' : 'Escriba el pasaporte del paciente.');
      return;
    }
    const errorDocumento = validar(tipo, documento);
    if (errorDocumento) {
      setError(errorDocumento);
      return;
    }
    if (doctores.length > 0 && !seguro.doctorId) {
      setError('Elija el doctor que atiende al paciente.');
      return;
    }
    if (!seguro.ars.trim()) {
      setError('Escriba o elija la ARS del paciente.');
      return;
    }
    setError(null);
    setGuardando(true);
    try {
      const resultado = await crearPaciente(nombre, tipo, documento, seguro);
      if (resultado.estado === 'existente') {
        Alert.alert(
          'Este paciente ya existe',
          `Ese documento pertenece a ${resultado.paciente.nombre}. Se abrirá su ficha; ahí puede cambiar su doctor, ARS y número de asegurado.`,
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
        <Text style={estilos.etiqueta}>{tipo === 'cedula' ? 'Cédula' : 'Pasaporte'}</Text>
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

      <CamposSeguro valor={seguro} onCambio={setSeguro} doctores={doctores} />

      {error && <Text style={estilos.error}>{error}</Text>}
      <Boton titulo="Guardar paciente" onPress={guardar} cargando={guardando} />
    </ScrollView>
  );
}
